package dev.marzahn.gloriana.ui.rendering.web

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dev.marzahn.gloriana.logic.app.fallingBackTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume

internal class AndroidWebViewHardeningTarget(
  private val webView: WebView,
) : WebViewHardeningTarget {
  @Suppress("DEPRECATION")
  @SuppressLint("SetJavaScriptEnabled")
  override fun applySettings(settings: HardenedWebViewSettings) {
    val webSettings = webView.settings
    webSettings.javaScriptEnabled = settings.javaScriptEnabled
    webSettings.javaScriptCanOpenWindowsAutomatically = settings.javaScriptCanOpenWindowsAutomatically
    webSettings.setSupportMultipleWindows(settings.supportMultipleWindows)
    webSettings.allowFileAccess = settings.allowFileAccess
    webSettings.allowContentAccess = settings.allowContentAccess
    webSettings.allowFileAccessFromFileURLs = settings.allowFileAccessFromFileUrls
    webSettings.allowUniversalAccessFromFileURLs = settings.allowUniversalAccessFromFileUrls
    webSettings.domStorageEnabled = settings.domStorageEnabled
    webSettings.databaseEnabled = settings.databaseEnabled
    webSettings.setGeolocationEnabled(settings.geolocationEnabled)
    webSettings.blockNetworkLoads = settings.blockNetworkLoads
    if (settings.noCache) {
      webSettings.cacheMode = WebSettings.LOAD_NO_CACHE
    }
    if (settings.blockMixedContent) {
      webSettings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
      WebSettingsCompat.setSafeBrowsingEnabled(webSettings, settings.safeBrowsingEnabled)
    }
  }

  override fun disableCookies() {
    val cookies = CookieManager.getInstance()
    AndroidDeadProxy.SignInGuard.disableCookiesForHardenedView {
      cookies.setAcceptThirdPartyCookies(webView, false)
    }
  }

  override fun disableServiceWorkers() {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE)) return
    val controller = ServiceWorkerControllerCompat.getInstance()
    val swSettings = controller.serviceWorkerWebSettings
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_CONTENT_ACCESS)) {
      swSettings.allowContentAccess = false
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_FILE_ACCESS)) {
      swSettings.allowFileAccess = false
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BLOCK_NETWORK_LOADS)) {
      swSettings.blockNetworkLoads = true
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)) {
      controller.setServiceWorkerClient(BlockingServiceWorkerClient)
    }
  }

  override fun installDocumentStartScript(script: String, allowedOrigins: Set<String>) {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
      WebViewCompat.addDocumentStartJavaScript(webView, script, allowedOrigins)
    }
  }
}

private object BlockingServiceWorkerClient : ServiceWorkerClientCompat() {
  override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse =
    refusedWebResourceResponse()
}

object AndroidDeadProxy {
  internal val Process: ProcessDeadProxy = ProcessDeadProxy(::installAndAwait)

  val SignInGuard: InteractiveSignInWebViewGuard = InteractiveSignInWebViewGuard(
    deadProxy = Process,
    clearProxy = ::clearAndAwait,
    setAcceptCookies = { accepted ->
      fallingBackTo(Unit) { CookieManager.getInstance().setAcceptCookie(accepted) }
    },
  )

  private suspend fun installAndAwait(proxyRule: String): Boolean = withContext(Dispatchers.Main.immediate) {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return@withContext false
    try {
      suspendCancellableCoroutine { continuation ->
        val config = ProxyConfig.Builder()
          .addProxyRule(proxyRule)
          .removeImplicitRules()
          .build()
        ProxyController.getInstance().setProxyOverride(config, Runnable::run) {
          if (continuation.isActive) continuation.resume(true)
        }
      }
    } catch (_: IllegalArgumentException) {
      false
    } catch (_: UnsupportedOperationException) {
      false
    }
  }

  private suspend fun clearAndAwait(): Boolean = withContext(Dispatchers.Main.immediate) {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return@withContext true
    try {
      suspendCancellableCoroutine { continuation ->
        ProxyController.getInstance().clearProxyOverride(Runnable::run) {
          if (continuation.isActive) continuation.resume(true)
        }
      }
    } catch (_: IllegalArgumentException) {
      false
    } catch (_: UnsupportedOperationException) {
      false
    }
  }
}

internal fun refusedWebResourceResponse(): WebResourceResponse =
  WebResourceResponse(
    "text/plain",
    "utf-8",
    WebAssetResponder.STATUS_FORBIDDEN,
    WebAssetResponder.REASON_FORBIDDEN,
    WebAssetResponder.StandardHeaders,
    ByteArrayInputStream(ByteArray(0)),
  )

internal fun WebAssetResponse.toAndroidResponse(): WebResourceResponse = when (this) {
  is WebAssetResponse.Served -> WebResourceResponse(
    mimeType,
    encoding,
    WebAssetResponder.STATUS_OK,
    WebAssetResponder.REASON_OK,
    headers,
    ByteArrayInputStream(body),
  )
  WebAssetResponse.Refused -> refusedWebResourceResponse()
}

internal class HardenedWebChromeClient : WebChromeClient() {
  override fun onCreateWindow(
    view: WebView?,
    isDialog: Boolean,
    isUserGesture: Boolean,
    resultMsg: android.os.Message?,
  ): Boolean = false

  override fun onGeolocationPermissionsShowPrompt(
    origin: String?,
    callback: GeolocationPermissions.Callback?,
  ) {
    callback?.invoke(origin, false, false)
  }

  override fun onPermissionRequest(request: PermissionRequest?) {
    request?.deny()
  }

  override fun onJsAlert(
    view: WebView?,
    url: String?,
    message: String?,
    result: JsResult?,
  ): Boolean {
    result?.cancel()
    return true
  }

  override fun onJsConfirm(
    view: WebView?,
    url: String?,
    message: String?,
    result: JsResult?,
  ): Boolean {
    result?.cancel()
    return true
  }

  override fun onJsPrompt(
    view: WebView?,
    url: String?,
    message: String?,
    defaultValue: String?,
    result: JsPromptResult?,
  ): Boolean {
    result?.cancel()
    return true
  }

  override fun onJsBeforeUnload(
    view: WebView?,
    url: String?,
    message: String?,
    result: JsResult?,
  ): Boolean {
    result?.cancel()
    return true
  }
}
