package dev.marzahn.gloriana.ui.rendering.web.live

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.snapshots.PageReader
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
    initialHeightPx: Int,
    onStateChange: (LiveWebState) -> Unit,
    onLinkTap: (String) -> Unit,
    modifier: Modifier,
  ) {
    val latestCallback by rememberUpdatedState(onStateChange)
    val latestLinkTap by rememberUpdatedState(onLinkTap)
    var activeRenderer by remember { mutableStateOf<AndroidWebRenderer?>(null) }
    val widthPx = request.environment.widthPx
    var pageHeightPx by remember(request) { mutableIntStateOf(liveHeightPx(initialHeightPx, widthPx)) }
    val followPageHeight = remember(request) {
      View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
        if (view.height > 0) pageHeightPx = liveHeightPx(view.height, widthPx)
      }
    }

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

    val renderer = activeRenderer
    val reader = remember(renderer) { renderer?.let { PageReader(it.webView) } }
    val taps = request.rememberSectionTaps(reader) { read(it) }
    AndroidView(
      factory = { context -> PageHeightFrame(context) },
      modifier = modifier.height(with(LocalDensity.current) { pageHeightPx.toDp() }),
      update = { container ->
        container.taps = taps
        attachWebView(container, renderer?.webView, followPageHeight)
      },
      onRelease = { container -> detachAll(container, followPageHeight) },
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

  private fun attachWebView(container: FrameLayout, webView: WebView?, followPageHeight: View.OnLayoutChangeListener) {
    if (webView == null) {
      detachAll(container, followPageHeight)
    } else if (webView.parent !== container) {
      detachFromParent(webView)
      detachAll(container, followPageHeight)
      webView.addOnLayoutChangeListener(followPageHeight)
      container.addView(
        webView,
        FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT,
        ),
      )
    }
  }

  private fun detachAll(container: FrameLayout, followPageHeight: View.OnLayoutChangeListener) {
    for (index in 0 until container.childCount) {
      container.getChildAt(index).removeOnLayoutChangeListener(followPageHeight)
    }
    container.removeAllViews()
  }

  private fun detachFromParent(webView: WebView) {
    val parent = webView.parent as? ViewGroup ?: return
    parent.removeView(webView)
  }
}

internal class SectionWebView(context: Context) : WebView(context) {
  override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider? {
    val provider = super.getAccessibilityNodeProvider()
    val frame = parent as? PageHeightFrame
    if (provider == null || frame?.taps == null) return provider
    return object : AccessibilityNodeProvider() {
      override fun createAccessibilityNodeInfo(id: Int) = provider.createAccessibilityNodeInfo(id)
      override fun findFocus(focus: Int) = provider.findFocus(focus)
      override fun findAccessibilityNodeInfosByText(text: String, id: Int) =
        provider.findAccessibilityNodeInfosByText(text, id)

      override fun addExtraDataToAccessibilityNodeInfo(
        id: Int, info: AccessibilityNodeInfo, key: String, args: Bundle?,
      ) = provider.addExtraDataToAccessibilityNodeInfo(id, info, key, args)

      override fun performAction(id: Int, action: Int, args: Bundle?): Boolean {
        fun dispatch() = provider.performAction(id, action, args)
        val taps = frame.taps
        val center = if (action == AccessibilityNodeInfo.ACTION_CLICK) clickCenter(id) else null
        return if (taps != null && center != null) taps.activateAt(center, ::dispatch) else dispatch()
      }

      private fun clickCenter(id: Int): Offset? {
        val bounds = Rect()
        provider.createAccessibilityNodeInfo(id)?.getBoundsInScreen(bounds)
        if (bounds.isEmpty) return null
        val origin = IntArray(2)
        getLocationOnScreen(origin)
        return Offset(bounds.exactCenterX() - origin[0], bounds.exactCenterY() - origin[1])
      }
    }
  }
}

private class PageHeightFrame(context: Context) : FrameLayout(context) {
  private var sizing: LivePageHeight? = null
  var taps: SectionTaps? = null

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    val activates = when (event.keyCode) {
      KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER ->
        event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
      KeyEvent.KEYCODE_SPACE -> event.action == KeyEvent.ACTION_UP && !event.isCanceled
      else -> false
    }
    if (activates) taps?.activateFocused()
    return super.dispatchKeyEvent(event)
  }

  override fun dispatchTouchEvent(event: MotionEvent): Boolean {
    val position = Offset(event.x, event.y)
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> taps?.start(position, event.eventTime)
      MotionEvent.ACTION_MOVE -> taps?.move(position)
      MotionEvent.ACTION_UP -> taps?.finish(position, event.eventTime)
      else -> taps?.cancel()
    }
    return super.dispatchTouchEvent(event)
  }

  override fun onViewRemoved(child: View) {
    sizing = null
    super.onViewRemoved(child)
  }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val width = MeasureSpec.getSize(widthMeasureSpec)
    val height = MeasureSpec.getSize(heightMeasureSpec)
    setMeasuredDimension(width, height)
    val page = getChildAt(0) ?: return
    val bounds = sizing ?: LivePageHeight(height, liveHeightLimit(width)).also { sizing = it }
    val exactWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
    page.measure(exactWidth, MeasureSpec.makeMeasureSpec(liveHeightLimit(width), MeasureSpec.AT_MOST))
    if (page.measuredHeight > 0) bounds.follow(page.measuredHeight)
    if (page.measuredHeight > bounds.current) {
      page.measure(exactWidth, MeasureSpec.makeMeasureSpec(bounds.current, MeasureSpec.AT_MOST))
    }
  }
}
