package dev.marzahn.gloriana.ui.rendering.web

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

  suspend fun acquire(): T

  suspend fun release(renderer: T)

  suspend fun discard(renderer: T)

  suspend fun close()
}

suspend inline fun <T : WebRenderer, R> WebRendererPool<T>.useRenderer(block: (T) -> R): R {
  val renderer = acquire()
  return try {
    block(renderer)
  } finally {
    release(renderer)
  }
}

class BoundedWebRendererPool<T : WebRenderer>(
  override val capacity: Int,
  private val create: suspend () -> T,
) : WebRendererPool<T> {
  init {
    require(capacity > 0) { "Pool capacity must be positive" }
  }

  private val permits = Semaphore(capacity)
  private val lock = Mutex()
  private val available = ArrayDeque<T>()
  private val inUse = LinkedHashSet<T>()
  private var closed = false

  override suspend fun acquire(): T {
    permits.acquire()
    val reused = lock.withLock {
      if (closed) {
        permits.release()
        error("WebRendererPool is closed")
      }
      val existing = available.removeFirstOrNull()
      if (existing != null) {
        inUse += existing
      }
      existing
    }
    return reused ?: createAndTrack()
  }

  private suspend fun createAndTrack(): T {
    var fresh: T? = null
    try {
      fresh = create()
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
