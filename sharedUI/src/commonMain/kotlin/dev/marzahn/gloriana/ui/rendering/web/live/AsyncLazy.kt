package dev.marzahn.gloriana.ui.rendering.web.live

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class AsyncLazy<T>(
  private val loader: suspend () -> T,
) {
  private val mutex = Mutex()
  private var loaded = false
  private var cached: T? = null

  @Suppress("UNCHECKED_CAST")
  suspend fun get(): T = mutex.withLock {
    if (!loaded) {
      cached = loader()
      loaded = true
    }
    cached as T
  }
}
