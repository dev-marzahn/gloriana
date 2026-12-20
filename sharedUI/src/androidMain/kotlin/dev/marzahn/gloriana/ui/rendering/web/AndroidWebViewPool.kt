package dev.marzahn.gloriana.ui.rendering.web

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.logic.images.ImageFetcher
import dev.marzahn.gloriana.ui.rendering.links.MessageLinkUrl
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.live.SectionWebView
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.time.Duration

private val slowWholeDocumentDrawEnabled = AtomicBoolean(false)

class AndroidWebRenderer internal constructor(
  val webView: WebView,
  val dark: Boolean,
  private val client: PoolWebViewClient,
  private val evaluateJavaScript: suspend () -> JavaScriptGateDecision,
  private val mainDispatcher: CoroutineDispatcher,
) : WebRenderer {
  @Volatile private var jsEnabled: Boolean = false

  override val javaScriptEnabled: Boolean
    get() = jsEnabled

  override suspend fun load(
    page: WebPage,
    javaScriptRequested: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ) {
    val allowJs = resolveAllowJs(javaScriptRequested)
    withContext(mainDispatcher) {
      applyLoad(page, allowJs, onLinkTap)
    }
  }

  internal suspend fun loadAndAwaitFinished(
    page: WebPage,
    javaScriptRequested: Boolean,
    timeout: Duration,
    onLinkTap: ((String) -> Unit)? = null,
  ): Boolean {
    val allowJs = resolveAllowJs(javaScriptRequested)
    return withContext(mainDispatcher) {
      try {
        withTimeoutOrNull(timeout) {
          suspendCancellableCoroutine { continuation ->
            client.onPageFinished = { url ->
              if (url == WebDocument.DOCUMENT_URL && continuation.isActive) {
                client.onPageFinished = null
                continuation.resume(Unit)
              }
            }
            continuation.invokeOnCancellation { client.onPageFinished = null }
            applyLoad(page, allowJs, onLinkTap)
          }
        } != null
      } finally {
        client.onPageFinished = null
      }
    }
  }

  override suspend fun reset() {
    withContext(mainDispatcher) {
      client.activePage = null
      client.onLinkTap = null
      client.onPageFinished = null
      jsEnabled = false
      webView.settings.javaScriptEnabled = false
      webView.setBackgroundColor(Color.TRANSPARENT)
      webView.setLayerType(View.LAYER_TYPE_NONE, null)
      webView.isVerticalScrollBarEnabled = true
      webView.isHorizontalScrollBarEnabled = true
      webView.stopLoading()
      webView.loadUrl("about:blank")
    }
  }

  override suspend fun destroy() {
    withContext(mainDispatcher) {
      client.activePage = null
      client.onLinkTap = null
      client.onPageFinished = null
      jsEnabled = false
      webView.stopLoading()
      webView.destroy()
    }
  }

  private suspend fun resolveAllowJs(javaScriptRequested: Boolean): Boolean =
    if (javaScriptRequested) {
      evaluateJavaScript().allowsJavaScript(requested = true)
    } else {
      false
    }

  @SuppressLint("SetJavaScriptEnabled")
  private fun applyLoad(
    page: WebPage,
    allowJs: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ) {
    jsEnabled = allowJs
    webView.settings.javaScriptEnabled = allowJs
    client.allowScripts = allowJs
    client.activePage = page
    client.onLinkTap = onLinkTap
    webView.loadUrl(WebDocument.DOCUMENT_URL)
  }
}

internal class PoolWebViewClient(
  private val fetchImage: suspend (String, AllowedWebImages) -> ImageFetchResult,
) : WebViewClient() {
  @Volatile var allowScripts = false
  @Volatile var activePage: WebPage? = null
  @Volatile var onLinkTap: ((String) -> Unit)? = null
  @Volatile var onPageFinished: ((String?) -> Unit)? = null

  override fun onPageFinished(view: WebView, url: String?) {
    onPageFinished?.invoke(url)
  }

  override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
    if (request.isForMainFrame && request.hasGesture()) {
      MessageLinkUrl.parse(request.url.toString())?.let { onLinkTap?.invoke(it.raw) }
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
    }.toAndroidResponse().apply {
      if (!allowScripts && request.url.toString() == WebDocument.DOCUMENT_URL) {
        val policy = WebDocument.ContentSecurityPolicy + ", script-src 'none'"
        responseHeaders = responseHeaders + ("Content-Security-Policy" to policy)
      }
    }
}

private fun Context.withNightMode(dark: Boolean): Context {
  val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
  val configuration = Configuration(resources.configuration).apply {
    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
  }
  val themeResId = if (dark) {
    android.R.style.Theme_Material
  } else {
    android.R.style.Theme_Material_Light
  }
  return ContextThemeWrapper(createConfigurationContext(configuration), themeResId)
}

@Suppress("DEPRECATION")
private fun applyWebViewDarkMode(webView: WebView, dark: Boolean) {
  if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK_STRATEGY)) {
    WebSettingsCompat.setForceDarkStrategy(
      webView.settings,
      WebSettingsCompat.DARK_STRATEGY_WEB_THEME_DARKENING_ONLY,
    )
  }
  if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
    WebSettingsCompat.setForceDark(
      webView.settings,
      if (dark) WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF,
    )
  }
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
    matches = { renderer, dark -> renderer.dark == dark },
  ) { dark, evaluateJavaScript ->
    withContext(mainDispatcher) {
      if (slowWholeDocumentDrawEnabled.compareAndSet(false, true)) {
        WebView.enableSlowWholeDocumentDraw()
      }
      val webView = SectionWebView(appContext.withNightMode(dark))
      val client = PoolWebViewClient(imageFetcher::fetch)
      AndroidWebViewHardening.applyTo(AndroidWebViewHardeningTarget(webView))
      applyWebViewDarkMode(webView, dark)
      webView.webChromeClient = HardenedWebChromeClient()
      webView.webViewClient = client
      AndroidWebRenderer(webView, dark, client, evaluateJavaScript, mainDispatcher)
    }
  }
}
