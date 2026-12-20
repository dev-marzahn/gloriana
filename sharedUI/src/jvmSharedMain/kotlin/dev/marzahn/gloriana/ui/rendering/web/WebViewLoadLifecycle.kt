package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration

internal interface WebViewLoadClient {
  val renderProcessGone: Boolean
  var onPageFinished: ((String?) -> Unit)?
  var onRenderProcessGone: (() -> Unit)?
}

internal class WebViewLoadController(
  private val client: WebViewLoadClient,
  private val evaluateJavaScript: suspend () -> JavaScriptGateDecision,
  private val mainDispatcher: CoroutineDispatcher,
  private val applyLoad: (page: WebPage, allowJs: Boolean, onLinkTap: ((String) -> Unit)?) -> Unit,
) {
  suspend fun load(
    page: WebPage,
    javaScriptRequested: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ) {
    if (client.renderProcessGone) return
    val allowJs = resolveAllowJs(javaScriptRequested)
    withContext(mainDispatcher) {
      if (client.renderProcessGone) return@withContext
      applyLoad(page, allowJs, onLinkTap)
    }
  }

  suspend fun loadAndAwaitFinished(
    page: WebPage,
    javaScriptRequested: Boolean,
    timeout: Duration,
    onLinkTap: ((String) -> Unit)? = null,
  ): Boolean {
    if (client.renderProcessGone) return false
    val allowJs = resolveAllowJs(javaScriptRequested)
    return withContext(mainDispatcher) {
      if (client.renderProcessGone) return@withContext false
      try {
        withTimeoutOrNull(timeout) {
          suspendCancellableCoroutine { continuation ->
            client.onPageFinished = { url ->
              if (url == WebDocument.DOCUMENT_URL && continuation.isActive) {
                client.onPageFinished = null
                client.onRenderProcessGone = null
                continuation.resume(true)
              }
            }
            client.onRenderProcessGone = {
              if (continuation.isActive) {
                client.onPageFinished = null
                client.onRenderProcessGone = null
                continuation.resume(false)
              }
            }
            continuation.invokeOnCancellation {
              client.onPageFinished = null
              client.onRenderProcessGone = null
            }
            applyLoad(page, allowJs, onLinkTap)
          }
        } == true
      } finally {
        client.onPageFinished = null
        client.onRenderProcessGone = null
      }
    }
  }

  private suspend fun resolveAllowJs(javaScriptRequested: Boolean): Boolean =
    if (javaScriptRequested) {
      evaluateJavaScript().allowsJavaScript(requested = true)
    } else {
      false
    }
}
