package dev.marzahn.gloriana.ui.rendering.web

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.logic.images.ImageFetcher
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

class AndroidWebRenderer internal constructor(
  val webView: WebView,
  private val client: PoolWebViewClient,
  private val evaluateJavaScript: suspend () -> JavaScriptGateDecision,
  private val mainDispatcher: CoroutineDispatcher,
) : WebRenderer {
  @Volatile private var jsEnabled: Boolean = false

  override val javaScriptEnabled: Boolean
    get() = jsEnabled

  @SuppressLint("SetJavaScriptEnabled")
  override suspend fun load(
    page: WebPage,
    javaScriptRequested: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ) {
    val allowJs = if (javaScriptRequested) {
      evaluateJavaScript().allowsJavaScript(requested = true)
    } else {
      false
    }
    withContext(mainDispatcher) {
      jsEnabled = allowJs
      webView.settings.javaScriptEnabled = allowJs
      client.activePage = page
      client.onLinkTap = onLinkTap
      webView.loadUrl(WebDocument.DOCUMENT_URL)
    }
  }

  override suspend fun reset() {
    withContext(mainDispatcher) {
      client.activePage = null
      client.onLinkTap = null
      jsEnabled = false
      webView.settings.javaScriptEnabled = false
      webView.stopLoading()
      webView.loadUrl("about:blank")
    }
  }

  override suspend fun destroy() {
    withContext(mainDispatcher) {
      client.activePage = null
      client.onLinkTap = null
      jsEnabled = false
      webView.stopLoading()
      webView.destroy()
    }
  }
}

internal class PoolWebViewClient(
  private val fetchImage: suspend (String, AllowedWebImages) -> ImageFetchResult,
) : WebViewClient() {
  @Volatile var activePage: WebPage? = null
  @Volatile var onLinkTap: ((String) -> Unit)? = null

  override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
    if (request.isForMainFrame && request.hasGesture()) {
      onLinkTap?.invoke(request.url.toString())
    }
    return true
  }

  override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
    runBlocking {
      WebAssetResponder.respond(
        url = request.url.toString(),
        method = request.method.orEmpty(),
        page = activePage,
        fetchImage = fetchImage,
      )
    }.toAndroidResponse()
}

fun androidWebViewPool(
  context: Context,
  imageFetcher: ImageFetcher,
  gate: JavaScriptGate,
  deadProxy: ProcessDeadProxy = AndroidDeadProxy.Process,
  capacity: Int = AndroidWebViewHardening.ANDROID_POOL_CAPACITY,
  mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
): WebRendererPool<AndroidWebRenderer> {
  val appContext = context.applicationContext
  return createGatedWebRendererPool(
    capacity = capacity,
    gate = gate,
    deadProxy = deadProxy,
  ) { evaluateJavaScript ->
    withContext(mainDispatcher) {
      val webView = WebView(appContext)
      val client = PoolWebViewClient(imageFetcher::fetch)
      AndroidWebViewHardening.applyTo(AndroidWebViewHardeningTarget(webView))
      webView.webChromeClient = HardenedWebChromeClient()
      webView.webViewClient = client
      AndroidWebRenderer(webView, client, evaluateJavaScript, mainDispatcher)
    }
  }
}
