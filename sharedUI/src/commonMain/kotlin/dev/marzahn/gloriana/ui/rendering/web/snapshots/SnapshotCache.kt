package dev.marzahn.gloriana.ui.rendering.web.snapshots

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_REMEMBERED_HEIGHTS = 512

class SnapshotCache(budget: SnapshotCacheBudget) {
  constructor(maxBytes: Long) : this(SnapshotCacheBudget { maxBytes })

  internal constructor(budget: SnapshotCacheBudget, inFlightMutex: Mutex) : this(budget) {
    renders = InFlightRenders(this, inFlightMutex)
  }

  val maxBytes: Long = budget.budgetBytes().also {
    require(it > 0L) { "Snapshot cache budget must be positive" }
  }

  private val mutex = Mutex()
  private val entries = LinkedHashMap<SnapshotKey, SnapshotBitmap>()
  private val lastKnownHeights = LinkedHashMap<String, Int>()
  private var activeEnvironment: SnapshotEnvironment? = null
  private var usedBytesCount: Long = 0L
  internal var renders = InFlightRenders(this)
    private set

  fun seenBeforeNow(key: SnapshotKey, environment: SnapshotEnvironment): SnapshotSeenBefore? {
    if (!mutex.tryLock()) return null
    return try {
      SnapshotSeenBefore(entries[key], lastKnownHeights[key.htmlHash]).takeIf { environment == activeEnvironment }
    } finally {
      mutex.unlock()
    }
  }

  suspend fun get(key: SnapshotKey, environment: SnapshotEnvironment): SnapshotBitmap? = mutex.withLock {
    syncEnvironmentLocked(environment)
    touchLocked(key)
  }

  suspend fun put(
    key: SnapshotKey,
    environment: SnapshotEnvironment,
    bitmap: SnapshotBitmap,
  ): Boolean = bitmap.heightMeasured && mutex.withLock {
    val current = activeEnvironment
    if (current != null && current != environment) {
      return@withLock false
    }
    if (current == null) {
      activeEnvironment = environment
    }
    putForActiveEnvironmentLocked(key, bitmap)
  }

  suspend fun lastKnownHeightPx(htmlHash: String, environment: SnapshotEnvironment): Int? = mutex.withLock {
    syncEnvironmentLocked(environment)
    lastKnownHeights[htmlHash]
  }

  suspend fun usedBytes(): Long = mutex.withLock { usedBytesCount }

  suspend fun entryCount(): Int = mutex.withLock { entries.size }

  private fun syncEnvironmentLocked(environment: SnapshotEnvironment) {
    val previous = activeEnvironment
    if (previous == environment) return
    if (previous != null) {
      entries.clear()
      usedBytesCount = 0L
      if (heightsInvalidated(previous, environment)) {
        lastKnownHeights.clear()
      }
    }
    activeEnvironment = environment
  }

  private fun touchLocked(key: SnapshotKey): SnapshotBitmap? {
    val existing = entries.remove(key) ?: return null
    entries[key] = existing
    return existing
  }

  private fun putForActiveEnvironmentLocked(key: SnapshotKey, bitmap: SnapshotBitmap): Boolean {
    recordHeightLocked(key.htmlHash, bitmap.contentHeightPx)
    if (bitmap.byteSize > maxBytes) {
      removeLocked(key)
      return false
    }
    removeLocked(key)
    while (usedBytesCount + bitmap.byteSize > maxBytes && entries.isNotEmpty()) {
      val eldest = entries.keys.first()
      removeLocked(eldest)
    }
    entries[key] = bitmap
    usedBytesCount += bitmap.byteSize
    return true
  }

  private fun removeLocked(key: SnapshotKey) {
    val removed = entries.remove(key) ?: return
    usedBytesCount = (usedBytesCount - removed.byteSize).coerceAtLeast(0L)
  }

  private fun recordHeightLocked(htmlHash: String, heightPx: Int) {
    lastKnownHeights.remove(htmlHash)
    lastKnownHeights[htmlHash] = heightPx
    if (lastKnownHeights.size > MAX_REMEMBERED_HEIGHTS) {
      val eldest = lastKnownHeights.keys.firstOrNull()
      if (eldest != null) lastKnownHeights.remove(eldest)
    }
  }
}

internal class InFlightRenders(
  private val cache: SnapshotCache,
  private val mutex: Mutex = Mutex(),
) {
  private val active = mutableMapOf<Pair<SnapshotKey, SnapshotEnvironment>, CompletableDeferred<SnapshotResult>>()

  suspend fun getOrRender(
    key: SnapshotKey,
    environment: SnapshotEnvironment,
    render: suspend () -> SnapshotResult,
  ): SnapshotResult {
    cache.get(key, environment)?.let { return SnapshotResult.Ready(it) }
    val slot = key to environment
    var outcome: SnapshotResult? = null
    while (outcome == null) {
      val (deferred, isOwner) = acquire(slot)
      outcome = if (isOwner) {
        renderAsOwner(slot, deferred, key, environment, render)
      } else {
        awaitShared(deferred, key, environment)
      }
    }
    return outcome
  }

  private suspend fun acquire(
    slot: Pair<SnapshotKey, SnapshotEnvironment>,
  ): Pair<CompletableDeferred<SnapshotResult>, Boolean> = mutex.withLock {
    val existing = active[slot]
    if (existing != null) {
      existing to false
    } else {
      CompletableDeferred<SnapshotResult>().also { active[slot] = it } to true
    }
  }

  private suspend fun awaitShared(
    deferred: CompletableDeferred<SnapshotResult>,
    key: SnapshotKey,
    environment: SnapshotEnvironment,
  ): SnapshotResult? = try {
    deferred.await()
  } catch (cancelled: CancellationException) {
    if (!currentCoroutineContext().isActive) throw cancelled
    cache.get(key, environment)?.let { SnapshotResult.Ready(it) }
  }

  @Suppress("TooGenericExceptionCaught")
  private suspend fun renderAsOwner(
    slot: Pair<SnapshotKey, SnapshotEnvironment>,
    deferred: CompletableDeferred<SnapshotResult>,
    key: SnapshotKey,
    environment: SnapshotEnvironment,
    render: suspend () -> SnapshotResult,
  ): SnapshotResult = try {
    val result = render().also {
      if (it is SnapshotResult.Ready) cache.put(key, environment, it.bitmap)
    }
    finishSlot(slot, deferred) { deferred.complete(result) }
    result
  } catch (cancelled: CancellationException) {
    finishSlot(slot, deferred) { deferred.cancel(cancelled) }
    throw cancelled
  } catch (error: Throwable) {
    finishSlot(slot, deferred) { deferred.completeExceptionally(error) }
    throw error
  }

  private suspend fun finishSlot(
    slot: Pair<SnapshotKey, SnapshotEnvironment>,
    deferred: CompletableDeferred<SnapshotResult>,
    complete: () -> Unit,
  ) = withContext(NonCancellable) {
    mutex.withLock {
      if (active[slot] === deferred) active.remove(slot)
    }
    complete()
  }
}

class SnapshotSeenBefore(val bitmap: SnapshotBitmap?, val lastKnownHeightPx: Int?)

internal suspend fun SnapshotCache.getOrRender(
  key: SnapshotKey,
  environment: SnapshotEnvironment,
  render: suspend () -> SnapshotResult,
): SnapshotResult = renders.getOrRender(key, environment, render)

private fun heightsInvalidated(previous: SnapshotEnvironment, current: SnapshotEnvironment): Boolean =
  previous.widthPx != current.widthPx ||
    previous.fontSizeCssPx != current.fontSizeCssPx ||
    previous.density != current.density ||
    previous.loadImages != current.loadImages
