package dev.marzahn.gloriana.desktop.di

import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefApp
import dev.marzahn.gloriana.ui.rendering.web.DesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import java.util.concurrent.atomic.AtomicReference

class DesktopJcefLifecycle {
  private val activePool = AtomicReference<WebRendererPool<DesktopWebRenderer>?>(null)

  internal fun track(pool: WebRendererPool<DesktopWebRenderer>): WebRendererPool<DesktopWebRenderer> {
    activePool.set(pool)
    return pool
  }

  suspend fun closeIfInitialized() {
    val pool = activePool.getAndSet(null) ?: return
    try {
      pool.close()
    } finally {
      DesktopJcefApp.disposeIfInitialized()
    }
  }
}
