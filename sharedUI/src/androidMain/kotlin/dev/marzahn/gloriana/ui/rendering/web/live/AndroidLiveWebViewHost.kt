package dev.marzahn.gloriana.ui.rendering.web.live

import android.content.Context
import android.graphics.Canvas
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.viewinterop.AndroidView
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.snapshots.PageReader
import dev.marzahn.gloriana.ui.rendering.web.snapshots.awaitVisualState
import dev.marzahn.gloriana.ui.rendering.web.snapshots.layoutWebView
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val LIVE_LOAD_TIMEOUT: Duration = 10.seconds
private val LIVE_SHOW_TIMEOUT: Duration = 1.seconds

private suspend fun View.awaitAttached() {
  if (isAttachedToWindow) return
  suspendCancellableCoroutine { continuation ->
    val listener = object : View.OnAttachStateChangeListener {
      override fun onViewAttachedToWindow(view: View) {
        view.removeOnAttachStateChangeListener(this)
        continuation.resume(Unit)
      }

      override fun onViewDetachedFromWindow(view: View) = Unit
    }
    addOnAttachStateChangeListener(listener)
    continuation.invokeOnCancellation { removeOnAttachStateChangeListener(listener) }
  }
}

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

    LaunchedEffect(request) {
      runPooledLiveSession(
        pool = pool,
        dark = request.environment.theme.dark,
        prepare = { renderer ->
          prepareLiveWebView(renderer.webView, widthPx, liveHeightPx(initialHeightPx, widthPx))
        },
        loadAndAwait = { renderer ->
          renderer.loadAndAwaitFinished(
            page = request.page,
            javaScriptRequested = request.javaScriptRequested,
            timeout = LIVE_LOAD_TIMEOUT,
            onLinkTap = { url -> latestLinkTap(url) },
          )
        },
        onReady = { activeRenderer = it },
        awaitShown = { renderer -> withContext(mainDispatcher) { awaitDrawnInPlace(renderer.webView) } },
        onCleanup = { renderer ->
          withContext(mainDispatcher) { detachFromParent(renderer.webView) }
        },
        onStateChange = { latestCallback(it) },
        releasePolicy = LiveReleasePolicy.Discard,
      )
    }

    val renderer = activeRenderer
    val reader = remember(renderer) { renderer?.let { PageReader(it.webView) } }
    val density = request.environment.density
    val extent = remember(reader, density) { reader?.let { PageExtentReads(density, it::read) } }
    var extentPx by remember(extent) { mutableStateOf<Int?>(null) }
    LaunchedEffect(extent) { withContext(mainDispatcher) { extent?.follow { extentPx = it } } }
    val touchRetargeting = remember(renderer) {
      TapTargeting.RetargetedByThePage {
        withContext(mainDispatcher) { renderer?.webView?.awaitVisualState(LIVE_SHOW_TIMEOUT) }
      }
    }
    val taps = request.rememberSectionTaps(reader, touchRetargeting) { read(it) }
    val startHeightPx = liveHeightPx(initialHeightPx, widthPx)
    var pageHeightPx by remember(request) { mutableIntStateOf(startHeightPx) }
    val anchor = LocalSectionMoveAnchor.current
    AndroidView(
      factory = { context -> PageHeightFrame(context, startHeightPx) },
      modifier = modifier.sizedByPage { pageHeightPx },
      update = { container ->
        container.onPageHeight = { pageHeightPx = it }
        container.moving.anchor = anchor
        container.taps = taps
        container.toggles = request.sectionToggles
        container.startHeightPx = startHeightPx
        attachWebView(container, renderer?.webView)
        container.onPageDrawn = { extent?.request() }
        container.pageExtentPx = extentPx
      },
      onRelease = { container -> container.removeAllViews() },
    )
  }

  private suspend fun prepareLiveWebView(webView: WebView, widthPx: Int, heightPx: Int) {
    withContext(mainDispatcher) {
      detachFromParent(webView)
      webView.setBackgroundColor(Color.TRANSPARENT)
      webView.settings.offscreenPreRaster = true
      webView.setLayerType(View.LAYER_TYPE_NONE, null)
      webView.isVerticalScrollBarEnabled = false
      webView.isHorizontalScrollBarEnabled = false
      layoutWebView(webView, widthPx, heightPx)
      webView.scrollTo(0, 0)
    }
  }

  private suspend fun awaitDrawnInPlace(webView: WebView) {
    withTimeoutOrNull(LIVE_SHOW_TIMEOUT) {
      webView.awaitAttached()
      webView.awaitVisualState(LIVE_SHOW_TIMEOUT)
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
          ViewGroup.LayoutParams.WRAP_CONTENT,
        ),
      )
    }
  }

  private fun detachFromParent(webView: WebView) {
    val parent = webView.parent as? ViewGroup ?: return
    parent.removeView(webView)
  }
}

internal class SectionWebView(context: Context) : WebView(context) {
  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    (parent as? PageHeightFrame)?.onPageDrawn()
  }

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
        if (center != null) frame.moving.end()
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

private fun Modifier.sizedByPage(pageHeightPx: () -> Int): Modifier = layout { measurable, constraints ->
  val frame = measurable.measure(constraints)
  layout(frame.width, pageHeightPx()) { frame.place(0, 0) }
}

private class PageHeightFrame(context: Context, var startHeightPx: Int) : FrameLayout(context), LivePageSurface {
  override var sizing: LivePageHeight? = null
    private set
  private val driver = LiveSectionDriver(this)
  val moving: SectionMoving get() = driver.moving
  var taps: SectionTaps? = null
  override var toggles: SectionToggles? = null
  var onPageHeight: (Int) -> Unit = {}
  var onPageDrawn: () -> Unit = {}
  override var pageExtentPx: Int? = null
    set(px) {
      if (field == px) return
      field = px
      requestLayout()
    }
  private val heldKeys = HeldKeys<KeyEvent> { super.dispatchKeyEvent(it) }

  override val host: View get() = this
  override val page: WebView? get() = getChildAt(0) as? WebView

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    val read = taps?.takeIf { event.activatesFocus() }?.let { activating ->
      SectionRead { onRead ->
        moving.end()
        activating.activateFocused { post(onRead) }
      }
    }
    return heldKeys.hold(KeyEvent(event), read) || super.dispatchKeyEvent(event)
  }

  private fun KeyEvent.activatesFocus(): Boolean = when (keyCode) {
    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER ->
      action == KeyEvent.ACTION_DOWN && repeatCount == 0
    KeyEvent.KEYCODE_SPACE -> action == KeyEvent.ACTION_UP && !isCanceled
    else -> false
  }

  override fun dispatchTouchEvent(event: MotionEvent): Boolean {
    val position = Offset(event.x, event.y)
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        driver.pressed()
        taps?.start(position, event.eventTime)
      }
      MotionEvent.ACTION_MOVE -> taps?.move(position)
      MotionEvent.ACTION_UP -> taps?.finish(position, event.eventTime)?.let { tap ->
        driver.released(tap, event)
        return true
      }
      else -> taps?.cancel()
    }
    return super.dispatchTouchEvent(event)
  }

  override fun deliverRelease(event: MotionEvent) {
    super.dispatchTouchEvent(event)
  }

  override fun resizeBeforeTheListFollows(heightPx: Int) {
    requestLayout()
    onPageHeight(heightPx)
  }

  override fun onViewRemoved(child: View) {
    moving.end()
    sizing = null
    super.onViewRemoved(child)
  }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val width = MeasureSpec.getSize(widthMeasureSpec)
    val pageHeight = measurePage(width)
    val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
      MeasureSpec.getSize(heightMeasureSpec)
    } else {
      pageHeight
    }
    setMeasuredDimension(width, height)
    onPageHeight(height)
  }

  private fun measurePage(width: Int): Int {
    val page = getChildAt(0) ?: return startHeightPx
    val bounds = sizing ?: LivePageHeight(startHeightPx, liveHeightLimit(width), toggles).also { sizing = it }
    pageExtentPx?.takeUnless { moving.active }?.let(bounds::follow)
    page.measure(exactly(width), exactly(bounds.surfaceHeight))
    return driver.shownPx ?: bounds.current
  }
}

private fun exactly(sizePx: Int): Int = View.MeasureSpec.makeMeasureSpec(sizePx, View.MeasureSpec.EXACTLY)
