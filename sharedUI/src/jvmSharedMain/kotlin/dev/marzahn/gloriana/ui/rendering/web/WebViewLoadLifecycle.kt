package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

internal interface WebViewLoadClient {
  val renderProcess: Job
  var onPageFinished: ((String?) -> Unit)?
}

internal suspend fun <T> Job.whileItRuns(onceEnded: T, work: suspend () -> T): T = coroutineScope {
  val result = async { work() }
  select {
    onJoin {
      result.cancel()
      onceEnded
    }
    result.onAwait { it }
  }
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
    if (!client.renderProcess.isActive) return
    val allowJs = resolveAllowJs(javaScriptRequested)
    withContext(mainDispatcher) {
      if (!client.renderProcess.isActive) return@withContext
      applyLoad(page, allowJs, onLinkTap)
    }
  }

  suspend fun loadAndAwaitFinished(
    page: WebPage,
    javaScriptRequested: Boolean,
    timeout: Duration,
    onLinkTap: ((String) -> Unit)? = null,
  ): Boolean {
    if (!client.renderProcess.isActive) return false
    val allowJs = resolveAllowJs(javaScriptRequested)
    return withContext(mainDispatcher) {
      if (!client.renderProcess.isActive) return@withContext false
      val finished = CompletableDeferred<Unit>()
      client.onPageFinished = { url -> if (url == WebDocument.DOCUMENT_URL) finished.complete(Unit) }
      try {
        applyLoad(page, allowJs, onLinkTap)
        withTimeoutOrNull(timeout) {
          client.renderProcess.whileItRuns(onceEnded = false) {
            finished.await()
            true
          }
        } == true
      } finally {
        client.onPageFinished = null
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
