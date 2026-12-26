package dev.marzahn.gloriana.ui.rendering.web

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import org.cef.browser.CefBrowser

internal class DesktopBrowserSession(
  private val disposeClient: () -> Unit,
  private val fetchScope: CoroutineScope,
  private val openBrowser: () -> CefBrowser,
) {
  @Volatile private var opened: CefBrowser? = null

  val browser: CefBrowser get() = checkNotNull(opened) { "The browser session is not open" }

  fun open(): CefBrowser {
    check(opened == null && fetchScope.isActive) { "A browser session opens once, before it is closed" }
    return openBrowser().also { opened = it }
  }

  fun close() {
    fetchScope.cancel()
    try {
      opened?.close(true)
    } finally {
      disposeClient()
    }
  }
}
