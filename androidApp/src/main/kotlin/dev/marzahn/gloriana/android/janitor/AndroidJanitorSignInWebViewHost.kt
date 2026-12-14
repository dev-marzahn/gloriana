package dev.marzahn.gloriana.android.janitor

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInRetryPolicy
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInSessionTracker
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSupabaseSessionParser
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.AndroidDeadProxy
import dev.marzahn.gloriana.ui.rendering.web.SignInWebViewLease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal class AndroidJanitorSignInWebViewHost(
  private val appScope: ApplicationScope,
) : JanitorSignInWebViewHost {
  override val isSupported: Boolean = true

  @Composable
  override fun Content(
    loginUrl: String,
    apiBaseUrl: String,
    attempt: Int,
    onResult: (JanitorSignInResult) -> Unit,
    modifier: Modifier,
  ) {
    val latestOnResult by rememberUpdatedState(onResult)
    var lease by remember { mutableStateOf<SignInWebViewLease?>(null) }
    var disposed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
      val entered = AndroidDeadProxy.SignInGuard.enter()
      if (disposed) {
        if (entered != null) {
          appScope.launch(Dispatchers.Main.immediate) {
            clearAndroidWebViewStorage()
            entered.release()
          }
        }
      } else if (entered == null) {
        latestOnResult(JanitorSignInResult.Failed(JanitorFailure.Offline))
      } else {
        lease = entered
      }
    }

    DisposableEffect(Unit) {
      onDispose {
        disposed = true
        val activeLease = lease
        lease = null
        appScope.launch(Dispatchers.Main.immediate) {
          clearAndroidWebViewStorage()
          activeLease?.release()
        }
      }
    }

    if (lease == null) return

    key(loginUrl, attempt) {
      SignInAttemptWebView(
        loginUrl = loginUrl,
        apiBaseUrl = apiBaseUrl,
        onResult = { latestOnResult(it) },
        modifier = modifier,
      )
    }
  }
}

@Composable
private fun SignInAttemptWebView(
  loginUrl: String,
  apiBaseUrl: String,
  onResult: (JanitorSignInResult) -> Unit,
  modifier: Modifier = Modifier,
) {
  var activeHandle by remember { mutableStateOf<SignInWebViewHandle?>(null) }

  DisposableEffect(Unit) {
    onDispose {
      activeHandle?.dispose()
      activeHandle = null
    }
  }

  AndroidView(
    factory = { context ->
      createSignInWebView(
        context = context,
        loginUrl = loginUrl,
        apiBaseUrl = apiBaseUrl,
        onResult = onResult,
      ).also { activeHandle = it }.webView
    },
    modifier = modifier,
  )
}

private class PopupBridgeRegistry(
  private val popupNavigationTimeoutMs: Long = JanitorSignInRetryPolicy.DEFAULT_HANDOFF_TIMEOUT_MS,
) {
  private val mainHandler = Handler(Looper.getMainLooper())
  private val bridges = mutableMapOf<WebView, Runnable>()

  fun register(bridge: WebView, onTimeout: Runnable) {
    bridges[bridge] = onTimeout
    mainHandler.postDelayed(onTimeout, popupNavigationTimeoutMs)
  }

  fun destroy(bridge: WebView?): Boolean {
    val timeout = bridge?.let(bridges::remove) ?: return false
    teardown(bridge, timeout)
    return true
  }

  fun destroyAll() {
    val snapshot = bridges.entries.toList()
    bridges.clear()
    snapshot.forEach { (bridge, timeout) -> teardown(bridge, timeout) }
  }

  private fun teardown(bridge: WebView, timeout: Runnable) {
    mainHandler.removeCallbacks(timeout)
    bridge.stopLoading()
    bridge.webChromeClient = null
    bridge.destroy()
  }
}

private class SignInWebViewHandle(
  val webView: WebView,
  private val tracker: JanitorSignInSessionTracker,
  private val popupBridges: PopupBridgeRegistry,
) {
  fun dispose() {
    tracker.dispose()
    popupBridges.destroyAll()
    webView.stopLoading()
    webView.webChromeClient = null
    webView.destroy()
  }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createSignInWebView(
  context: Context,
  loginUrl: String,
  apiBaseUrl: String,
  onResult: (JanitorSignInResult) -> Unit,
): SignInWebViewHandle {
  lateinit var webView: WebView
  val popupBridges = PopupBridgeRegistry()
  val tracker = JanitorSignInSessionTracker(
    apiBaseUrl = apiBaseUrl,
    readCookieSession = {
      CookieManager.getInstance().getCookie(apiBaseUrl)?.let(JanitorSupabaseSessionParser::parseFromCookieHeader)
    },
    readScriptSession = { deliver ->
      webView.evaluateJavascript(JanitorSupabaseSessionParser.SessionReadScript) { raw ->
        deliver(JanitorSupabaseSessionParser.parseFromScriptResult(raw))
      }
    },
    scheduleRetry = { delayMs, action -> webView.postDelayed(action, delayMs) },
    onTerminal = onResult,
  )
  webView = WebView(context).apply {
    layoutParams = ViewGroup.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.MATCH_PARENT,
    )
    with(settings) {
      javaScriptEnabled = true
      domStorageEnabled = true
      javaScriptCanOpenWindowsAutomatically = true
      setSupportMultipleWindows(true)
      allowFileAccess = false
      allowContentAccess = false
      setGeolocationEnabled(false)
      safeBrowsingEnabled = false
    }
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    webChromeClient = SignInWebChromeClient(tracker, popupBridges)
    webViewClient = SignInWebViewClient(tracker)
    loadUrl(loginUrl)
  }
  return SignInWebViewHandle(webView, tracker, popupBridges)
}

private class SignInWebChromeClient(
  private val tracker: JanitorSignInSessionTracker,
  private val popupBridges: PopupBridgeRegistry,
) : WebChromeClient() {
  override fun onCreateWindow(
    view: WebView?,
    isDialog: Boolean,
    isUserGesture: Boolean,
    resultMsg: Message?,
  ): Boolean {
    val transport = resultMsg?.obj as? WebView.WebViewTransport
    if (view == null || transport == null) return false
    val popupBridge = WebView(view.context).apply {
      webChromeClient = object : WebChromeClient() {
        override fun onCloseWindow(window: WebView?) {
          popupBridges.destroy(window ?: this@apply)
        }
      }
      webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(popupView: WebView?, request: WebResourceRequest?): Boolean {
          popupBridges.destroy(popupView ?: this@apply)
          val allowedUrl = JanitorSupabaseSessionParser.allowedNavigationTargetOrNull(request?.url?.toString())
          if (allowedUrl != null) {
            view.loadUrl(allowedUrl)
          } else {
            tracker.onNavigationLeftApp()
          }
          return true
        }

        override fun onRenderProcessGone(popupView: WebView?, detail: RenderProcessGoneDetail?): Boolean {
          popupBridges.destroy(popupView ?: this@apply)
          tracker.onRenderProcessGone()
          return true
        }
      }
    }
    val onPopupTimeout = Runnable {
      if (popupBridges.destroy(popupBridge)) {
        tracker.onNavigationLeftApp()
      }
    }
    popupBridges.register(popupBridge, onPopupTimeout)
    transport.webView = popupBridge
    resultMsg.sendToTarget()
    return true
  }

  override fun onGeolocationPermissionsShowPrompt(
    origin: String?,
    callback: GeolocationPermissions.Callback?,
  ) {
    callback?.invoke(origin, false, false)
  }

  override fun onPermissionRequest(request: PermissionRequest?) {
    request?.deny()
  }
}

private class SignInWebViewClient(
  private val tracker: JanitorSignInSessionTracker,
) : WebViewClient() {
  override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
    val blocked = request?.isForMainFrame == true &&
      JanitorSupabaseSessionParser.allowedNavigationTargetOrNull(request.url?.toString()) == null
    if (blocked) {
      tracker.onNavigationLeftApp()
    }
    return blocked
  }

  override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
    tracker.onUrlChanged(url)
  }

  override fun onPageFinished(view: WebView?, url: String?) {
    tracker.onPageLoaded(url)
  }

  override fun onReceivedError(
    view: WebView?,
    request: WebResourceRequest?,
    error: WebResourceError?,
  ) {
    if (request?.isForMainFrame == true) {
      tracker.onMainFrameLoadError(isAborted = false)
    }
  }

  override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
    tracker.onRenderProcessGone()
    return true
  }
}
