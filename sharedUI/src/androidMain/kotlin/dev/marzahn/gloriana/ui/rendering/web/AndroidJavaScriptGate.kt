package dev.marzahn.gloriana.ui.rendering.web

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.edit
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val PROBE_PREFS_NAME = "gloriana_webview_gate"
private const val KEY_PROBE_VERSION = "webview_version"
private const val KEY_PROBE_PASSED = "probe_passed"
private val SELF_PROBE_TIMEOUT: Duration = 10.seconds

class SharedPreferencesProbeResultStore(context: Context) : ProbeResultStore {
  private val prefs = context.applicationContext.getSharedPreferences(PROBE_PREFS_NAME, Context.MODE_PRIVATE)

  override fun readCachedResult(version: String): Boolean? {
    val storedVersion = prefs.getString(KEY_PROBE_VERSION, null)
    return if (storedVersion == version && prefs.contains(KEY_PROBE_PASSED)) {
      prefs.getBoolean(KEY_PROBE_PASSED, false)
    } else {
      null
    }
  }

  override fun writeResult(version: String, passed: Boolean) {
    prefs.edit {
      putString(KEY_PROBE_VERSION, version)
      putBoolean(KEY_PROBE_PASSED, passed)
    }
  }
}

class AndroidJavaScriptGate(
  context: Context,
  minimumVersion: WebViewVersion = AndroidWebViewHardening.MINIMUM_ANDROID_WEBVIEW_VERSION,
  probeResultStore: ProbeResultStore = SharedPreferencesProbeResultStore(context),
  private val deadProxy: ProcessDeadProxy = AndroidDeadProxy.Process,
  private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : JavaScriptGate {
  private val appContext = context.applicationContext

  private val delegate = VersionedJavaScriptGate(
    supportsRequiredFeatures = ::supportsRequiredWebViewFeatures,
    currentVersion = { WebViewCompat.getCurrentWebViewPackage(appContext)?.versionName },
    minimumVersion = minimumVersion,
    probeResultStore = probeResultStore,
    runSelfProbe = ::runSelfProbe,
  )

  override suspend fun evaluate(): JavaScriptGateDecision = delegate.evaluate()

  private fun supportsRequiredWebViewFeatures(): Boolean =
    WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
      WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)

  @SuppressLint("SetJavaScriptEnabled")
  private suspend fun runSelfProbe(): SelfProbeOutcome {
    if (!deadProxy.ensureInstalled()) return SelfProbeOutcome.Incomplete
    return withContext(mainDispatcher) {
      val webView = WebView(appContext)
      try {
        AndroidWebViewHardening.applyTo(AndroidWebViewHardeningTarget(webView))
        webView.settings.javaScriptEnabled = true
        webView.webChromeClient = HardenedWebChromeClient()
        val passed = withTimeoutOrNull(SELF_PROBE_TIMEOUT) {
          awaitProbeEvaluation(webView)
        }
        when (passed) {
          true -> SelfProbeOutcome.Passed
          false -> SelfProbeOutcome.Failed
          null -> SelfProbeOutcome.Incomplete
        }
      } finally {
        webView.stopLoading()
        webView.destroy()
      }
    }
  }

  private suspend fun awaitProbeEvaluation(webView: WebView): Boolean? =
    suspendCancellableCoroutine { continuation ->
      webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
          if (
            request.method.equals("GET", ignoreCase = true) &&
            request.url.toString() == AndroidWebViewSelfProbe.PROBE_URL
          ) {
            WebResourceResponse(
              WebDocument.MIME_TYPE,
              WebDocument.ENCODING,
              WebAssetResponder.STATUS_OK,
              WebAssetResponder.REASON_OK,
              AndroidWebViewSelfProbe.ProbeHeaders,
              ByteArrayInputStream(AndroidWebViewSelfProbe.PROBE_HTML.encodeToByteArray()),
            )
          } else {
            refusedWebResourceResponse()
          }

        override fun onPageFinished(view: WebView, url: String?) {
          if (url != AndroidWebViewSelfProbe.PROBE_URL || !continuation.isActive) return
          view.evaluateJavascript(AndroidWebViewSelfProbe.ProbeScript) { result ->
            if (continuation.isActive) {
              continuation.resume(AndroidWebViewSelfProbe.isPassedResult(result))
            }
          }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
          if (continuation.isActive) continuation.resume(null)
          return true
        }
      }
      webView.loadUrl(AndroidWebViewSelfProbe.PROBE_URL)
    }
}
