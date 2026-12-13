package dev.marzahn.gloriana.android.janitor

import android.annotation.SuppressLint
import android.content.Context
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSupabaseSessionParser
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.AndroidDeadProxy
import dev.marzahn.gloriana.ui.rendering.web.SignInWebViewLease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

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
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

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
        activeWebView?.let { webView ->
          webView.stopLoading()
          webView.webChromeClient = null
          webView.destroy()
        }
        activeWebView = null
        val activeLease = lease
        lease = null
        appScope.launch(Dispatchers.Main.immediate) {
          clearAndroidWebViewStorage()
          activeLease?.release()
        }
      }
    }

    if (lease == null) return

    val emitted = remember(loginUrl, attempt) { AtomicBoolean(false) }
    AndroidView(
      factory = { context ->
        createSignInWebView(
          context = context,
          apiBaseUrl = apiBaseUrl,
          emitted = emitted,
          onResult = { latestOnResult(it) },
        ).also { activeWebView = it }
      },
      update = { webView ->
        val currentTag = webView.tag as? Pair<*, *>
        val desired = loginUrl to attempt
        if (currentTag != desired) {
          webView.tag = desired
          webView.loadUrl(loginUrl)
        }
      },
      modifier = modifier,
    )
  }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createSignInWebView(
  context: Context,
  apiBaseUrl: String,
  emitted: AtomicBoolean,
  onResult: (JanitorSignInResult) -> Unit,
): WebView = WebView(context).apply {
  layoutParams = ViewGroup.LayoutParams(
    ViewGroup.LayoutParams.MATCH_PARENT,
    ViewGroup.LayoutParams.MATCH_PARENT,
  )
  with(settings) {
    javaScriptEnabled = true
    domStorageEnabled = true
    allowFileAccess = false
    allowContentAccess = false
    setGeolocationEnabled(false)
    safeBrowsingEnabled = false
  }
  CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
  webChromeClient = SignInWebChromeClient()
  webViewClient = SignInWebViewClient(apiBaseUrl, emitted, onResult)
}

private class SignInWebChromeClient : WebChromeClient() {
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
  private val apiBaseUrl: String,
  private val emitted: AtomicBoolean,
  private val onResult: (JanitorSignInResult) -> Unit,
) : WebViewClient() {
  override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
    if (emitted.compareAndSet(false, true)) {
      onResult(JanitorSignInResult.Failed(JanitorFailure.Offline))
    }
    return true
  }

  override fun onReceivedError(
    view: WebView?,
    request: WebResourceRequest?,
    error: WebResourceError?,
  ) {
    if (request?.isForMainFrame == true && emitted.compareAndSet(false, true)) {
      onResult(JanitorSignInResult.Failed(JanitorFailure.Offline))
    }
  }

  override fun onPageFinished(view: WebView?, url: String?) {
    val canRead = view != null &&
      url != null &&
      !emitted.get() &&
      JanitorSupabaseSessionParser.isSettledSignedInUrl(url, apiBaseUrl)
    if (!canRead) return

    val cookieHeader = runCatching { CookieManager.getInstance().getCookie(apiBaseUrl) }.getOrNull()
    val fromCookies = JanitorSupabaseSessionParser.parseFromCookieHeader(cookieHeader)
    if (fromCookies != null) {
      if (emitted.compareAndSet(false, true)) {
        onResult(JanitorSignInResult.SignedIn(fromCookies))
      }
    } else {
      view.evaluateJavascript(JanitorSupabaseSessionParser.SessionReadScript) { raw ->
        val fromScript = JanitorSupabaseSessionParser.parseFromScriptResult(raw)
        if (emitted.compareAndSet(false, true)) {
          val result = if (fromScript != null) {
            JanitorSignInResult.SignedIn(fromScript)
          } else {
            JanitorSignInResult.Failed(JanitorFailure.Unreadable)
          }
          onResult(result)
        }
      }
    }
  }
}
