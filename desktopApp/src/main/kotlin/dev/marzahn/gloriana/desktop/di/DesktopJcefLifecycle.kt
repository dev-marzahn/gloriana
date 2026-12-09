package dev.marzahn.gloriana.desktop.di

import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefRuntime
import dev.marzahn.gloriana.ui.rendering.web.DesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import java.util.concurrent.atomic.AtomicReference

class DesktopJcefLifecycle(
  private val runtime: DesktopJcefRuntime,
) {
  private val activePool = AtomicReference<WebRendererPool<DesktopWebRenderer>?>(null)

  fun start() {
    runtime.start()
  }

  internal fun track(pool: WebRendererPool<DesktopWebRenderer>): WebRendererPool<DesktopWebRenderer> {
    activePool.set(pool)
    return pool
  }

  suspend fun closeIfInitialized() {
    val pool = activePool.getAndSet(null)
    try {
      pool?.close()
    } finally {
      runtime.disposeIfInitialized()
    }
  }
}
