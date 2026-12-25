package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.withTimeoutOrNull
import org.cef.browser.CefBrowser
import kotlin.time.Duration

internal class DesktopPageLoader(
  private val browser: CefBrowser,
  private val requestState: DesktopRequestState,
  private val loadSignals: DesktopLoadSignals,
  private val evaluateJavaScript: suspend () -> JavaScriptGateDecision,
) {
  val javaScriptEnabled: Boolean get() = requestState.allowJavaScript

  suspend fun load(
    page: WebPage,
    javaScriptRequested: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ) = applyLoad(page, allowsJavaScript(javaScriptRequested), onLinkTap)

  suspend fun loadAndAwaitFinished(
    page: WebPage,
    javaScriptRequested: Boolean,
    timeout: Duration,
    onLinkTap: ((String) -> Unit)?,
  ): Boolean {
    val allowJs = allowsJavaScript(javaScriptRequested)
    return awaitLoad(WebDocument.DOCUMENT_URL, timeout) { applyLoad(page, allowJs, onLinkTap) }
  }

  suspend fun loadAboutBlank(timeout: Duration) {
    val _ = awaitLoad(DesktopJcefConfig.ABOUT_BLANK, timeout) {
      browser.stopLoad()
      browser.loadURL(DesktopJcefConfig.ABOUT_BLANK)
    }
  }

  fun forgetPage() {
    requestState.activePage = null
    requestState.allowJavaScript = false
    requestState.onLinkTap = null
  }

  fun stopWaiting() = loadSignals.clearLoadWait()

  private suspend fun allowsJavaScript(requested: Boolean): Boolean =
    requested && evaluateJavaScript().allowsJavaScript(requested = true)

  private fun applyLoad(page: WebPage, allowJs: Boolean, onLinkTap: ((String) -> Unit)?) {
    requestState.allowJavaScript = allowJs
    requestState.activePage = page
    requestState.onLinkTap = onLinkTap
    browser.loadURL(WebDocument.DOCUMENT_URL)
  }

  private suspend fun awaitLoad(url: String, timeout: Duration, startLoad: () -> Unit): Boolean {
    val done = loadSignals.armLoadWait(url)
    return try {
      startLoad()
      withTimeoutOrNull(timeout) { done.await() } == true
    } finally {
      loadSignals.clearLoadWait()
    }
  }
}
