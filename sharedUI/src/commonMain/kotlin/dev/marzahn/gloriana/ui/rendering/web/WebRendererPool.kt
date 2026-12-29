package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

interface WebRenderer {
  val javaScriptEnabled: Boolean

  suspend fun load(
    page: WebPage,
    javaScriptRequested: Boolean,
    onLinkTap: ((String) -> Unit)? = null,
  )

  suspend fun reset()

  suspend fun destroy()
}

interface WebRendererPool<T : WebRenderer> {
  val capacity: Int

  suspend fun acquire(dark: Boolean = false): T

  suspend fun release(renderer: T)

  suspend fun discard(renderer: T)

  suspend fun close()
}

suspend inline fun <T : WebRenderer, R> WebRendererPool<T>.useRenderer(
  dark: Boolean = false,
  block: (T) -> R,
): R {
  val renderer = acquire(dark)
  return try {
    block(renderer)
  } finally {
    failingAs(Unit) { release(renderer) }
  }
}

class BoundedWebRendererPool<T : WebRenderer>(
  override val capacity: Int,
  private val matches: (T, Boolean) -> Boolean,
  private val create: suspend (dark: Boolean) -> T,
) : WebRendererPool<T> {
  constructor(capacity: Int, create: suspend () -> T) : this(
    capacity = capacity,
    matches = { _, _ -> true },
    create = { create() },
  )

  init {
    require(capacity > 0) { "Pool capacity must be positive" }
  }

  private val permits = Semaphore(capacity)
  private val lock = Mutex()
  private val available = ArrayDeque<T>()
  private val inUse = LinkedHashSet<T>()
  private var closed = false

  override suspend fun acquire(dark: Boolean): T {
    permits.acquire()
    val (reused, stale) = lock.withLock {
      if (closed) {
        permits.release()
        error("WebRendererPool is closed")
      }
      val matchIndex = available.indexOfFirst { matches(it, dark) }
      if (matchIndex >= 0) {
        val existing = available.removeAt(matchIndex)
        inUse += existing
        existing to null
      } else {
        null to available.removeFirstOrNull()
      }
    }
    if (stale != null) {
      var destroyed = false
      try {
        withContext(NonCancellable) { stale.destroy() }
        destroyed = true
      } finally {
        if (!destroyed) permits.release()
      }
    }
    return reused ?: createAndTrack(dark)
  }

  private suspend fun createAndTrack(dark: Boolean): T {
    var fresh: T? = null
    try {
      fresh = create(dark)
    } finally {
      if (fresh == null) {
        permits.release()
      }
    }
    val closedDuringCreate = withContext(NonCancellable) {
      lock.withLock {
        if (closed) {
          true
        } else {
          inUse += fresh
          false
        }
      }
    }
    if (closedDuringCreate) {
      permits.release()
      fresh.destroy()
      error("WebRendererPool is closed")
    }
    return fresh
  }

  override suspend fun release(renderer: T) {
    val resetFailure = withContext(NonCancellable) {
      val owned = lock.withLock { inUse.remove(renderer) }
      if (!owned) return@withContext null

      val failure = runCatching { renderer.reset() }.exceptionOrNull()
      val destroyNow = lock.withLock {
        if (closed || failure != null) {
          true
        } else {
          available.addLast(renderer)
          false
        }
      }
      permits.release()
      if (destroyNow) {
        destroyAfterRelease(renderer, failure)
      }
      failure
    }
    if (resetFailure != null) throw resetFailure
  }

  override suspend fun discard(renderer: T) {
    withContext(NonCancellable) {
      val owned = lock.withLock { inUse.remove(renderer) }
      if (!owned) return@withContext
      permits.release()
      renderer.destroy()
    }
  }

  private suspend fun destroyAfterRelease(renderer: T, resetFailure: Throwable?) {
    if (resetFailure == null) {
      renderer.destroy()
    } else {
      val destroyFailure = runCatching { renderer.destroy() }.exceptionOrNull()
      if (destroyFailure is CancellationException) throw destroyFailure
      if (destroyFailure != null) resetFailure.addSuppressed(destroyFailure)
    }
  }

  override suspend fun close() {
    val toDestroy = withContext(NonCancellable) {
      lock.withLock {
        closed = true
        val drained = available.toList()
        available.clear()
        drained
      }
    }
    toDestroy.forEach { it.destroy() }
  }
}
