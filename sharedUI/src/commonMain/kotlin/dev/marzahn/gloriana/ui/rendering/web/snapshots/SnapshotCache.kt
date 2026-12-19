package dev.marzahn.gloriana.ui.rendering.web.snapshots

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val MAX_REMEMBERED_HEIGHTS = 512

class SnapshotCache(budget: SnapshotCacheBudget) {
  constructor(maxBytes: Long) : this(SnapshotCacheBudget { maxBytes })

  val maxBytes: Long = budget.budgetBytes().also {
    require(it > 0L) { "Snapshot cache budget must be positive" }
  }

  private val mutex = Mutex()
  private val entries = LinkedHashMap<SnapshotKey, SnapshotBitmap>()
  private val lastKnownHeights = LinkedHashMap<String, Int>()
  private var activeEnvironment: SnapshotEnvironment? = null
  private var usedBytesCount: Long = 0L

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

class SnapshotSeenBefore(val bitmap: SnapshotBitmap?, val lastKnownHeightPx: Int?)

private fun heightsInvalidated(previous: SnapshotEnvironment, current: SnapshotEnvironment): Boolean =
  previous.widthPx != current.widthPx ||
    previous.fontSizeCssPx != current.fontSizeCssPx ||
    previous.density != current.density ||
    previous.loadImages != current.loadImages
