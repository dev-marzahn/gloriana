package dev.marzahn.gloriana.ui.rendering.web.live

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val LIVE_LOAD_TIMEOUT: Duration = 10.seconds

class AndroidLiveWebViewHost(
  private val pool: WebRendererPool<AndroidWebRenderer>,
  private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : LiveWebViewHost {
  override val isSupported: Boolean = true

  @Composable
  override fun Content(
    request: LiveWebRequest,
    heightPx: Int,
    onStateChange: (LiveWebState) -> Unit,
    onLinkTap: (String) -> Unit,
    modifier: Modifier,
  ) {
    val latestCallback by rememberUpdatedState(onStateChange)
    val latestLinkTap by rememberUpdatedState(onLinkTap)
    var activeRenderer by remember { mutableStateOf<AndroidWebRenderer?>(null) }

    LaunchedEffect(request) {
      runPooledLiveSession(
        pool = pool,
        dark = request.environment.theme.dark,
        prepare = { renderer -> prepareLiveWebView(renderer.webView) },
        loadAndAwait = { renderer ->
          renderer.loadAndAwaitFinished(
            page = request.page,
            javaScriptRequested = request.javaScriptRequested,
            timeout = LIVE_LOAD_TIMEOUT,
            onLinkTap = { url -> latestLinkTap(url) },
          )
        },
        onReady = { activeRenderer = it },
        onCleanup = { renderer ->
          withContext(mainDispatcher) { detachFromParent(renderer.webView) }
        },
        onStateChange = { latestCallback(it) },
        releasePolicy = LiveReleasePolicy.Discard,
      )
    }

    AndroidView(
      factory = { context -> FrameLayout(context) },
      modifier = modifier,
      update = { container -> attachWebView(container, activeRenderer?.webView) },
      onRelease = { container -> container.removeAllViews() },
    )
  }

  private suspend fun prepareLiveWebView(webView: WebView) {
    withContext(mainDispatcher) {
      detachFromParent(webView)
      webView.setBackgroundColor(Color.TRANSPARENT)
      webView.setLayerType(View.LAYER_TYPE_NONE, null)
      webView.isVerticalScrollBarEnabled = false
      webView.isHorizontalScrollBarEnabled = false
      webView.scrollTo(0, 0)
    }
  }

  private fun attachWebView(container: FrameLayout, webView: WebView?) {
    if (webView == null) {
      container.removeAllViews()
    } else if (webView.parent !== container) {
      detachFromParent(webView)
      container.removeAllViews()
      container.addView(
        webView,
        FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        ),
      )
    }
  }

  private fun detachFromParent(webView: WebView) {
    val parent = webView.parent as? ViewGroup ?: return
    parent.removeView(webView)
  }
}
