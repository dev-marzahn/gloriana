package dev.marzahn.gloriana.ui.rendering.web.live

import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.LiveReveal
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.snapshots.PageReader
import dev.marzahn.gloriana.ui.rendering.web.snapshots.awaitVisualState
import dev.marzahn.gloriana.ui.rendering.web.snapshots.layoutWebView
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
    val widthPx = request.environment.widthPx
    val renderer = rememberLiveRenderer(request, initialHeightPx, onStateChange, onLinkTap)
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
    val anchor = LocalSectionMoveAnchor.current
    val reveal = anchor.reveal
    val coordinated = reveal.coordinated && request.sectionToggles?.easing == null
    val frameRef = remember(request) { arrayOfNulls<PageHeightFrame>(1) }
    val taps = request.rememberSectionTaps(
      renderer = reader,
      targeting = touchRetargeting,
      onApply = if (coordinated) {
        { live, apply ->
          applyCoordinatedSection(live, frameRef[0], renderer?.webView, extent, apply)
        }
      } else {
        null
      },
    ) { read(it) }
    val startHeightPx = liveHeightPx(initialHeightPx, widthPx)
    val pageHeightPx = remember(request) { mutableIntStateOf(startHeightPx) }
    AndroidView(
      factory = ::PageHeightFrame,
      modifier = modifier.sizedByPage(pageHeightCommit(coordinated, pageHeightPx)),
      update = { container ->
        frameRef[0] = container
        container.onPageHeight = { pageHeightPx.intValue = it }
        container.moving.anchor = anchor
        container.reveal = reveal
        container.taps = taps
        container.toggles = request.sectionToggles
        container.startHeightPx = startHeightPx
        attachWebView(container, renderer?.webView, widthPx)
        container.onPageDrawn = { extent?.request() }
        container.pageExtentPx = extentPx
      },
      onRelease = { container ->
        if (frameRef[0] === container) frameRef[0] = null
        container.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        container.clearFocus()
        container.removeAllViews()
      },
    )
  }

  @Composable
  private fun rememberLiveRenderer(
    request: LiveWebRequest,
    initialHeightPx: Int,
    onStateChange: (LiveWebState) -> Unit,
    onLinkTap: (String) -> Unit,
  ): AndroidWebRenderer? {
    val latestCallback by rememberUpdatedState(onStateChange)
    val latestLinkTap by rememberUpdatedState(onLinkTap)
    var activeRenderer by remember { mutableStateOf<AndroidWebRenderer?>(null) }
    val widthPx = request.environment.widthPx
    LaunchedEffect(request) {
      val steps = object : LivePageSteps<AndroidWebRenderer> {
        override suspend fun prepare(renderer: AndroidWebRenderer) =
          prepareLiveWebView(renderer.webView, widthPx, liveHeightPx(initialHeightPx, widthPx))

        override suspend fun loadAndAwait(renderer: AndroidWebRenderer): Boolean = renderer.loadAndAwaitFinished(
          page = request.page,
          javaScriptRequested = request.javaScriptRequested,
          timeout = LIVE_LOAD_TIMEOUT,
          onLinkTap = { url -> latestLinkTap(url) },
        )

        override fun onReady(renderer: AndroidWebRenderer?) {
          activeRenderer = renderer
        }

        override suspend fun awaitShown(renderer: AndroidWebRenderer) =
          withContext(mainDispatcher) { awaitDrawnInPlace(renderer.webView) }

        override suspend fun cleanUp(renderer: AndroidWebRenderer) =
          withContext(mainDispatcher) { detachFromParent(renderer.webView) }

        override fun processOf(renderer: AndroidWebRenderer) = renderer.renderProcess
      }
      runPooledLiveSession(pool, request.environment.theme.dark, steps, LiveReleasePolicy.Discard) {
        latestCallback(it)
      }
    }
    return activeRenderer
  }

  private suspend fun applyCoordinatedSection(
    live: LiveReveal?,
    container: PageHeightFrame?,
    webView: WebView?,
    extent: PageExtentReads?,
    apply: suspend () -> Unit,
  ) {
    var completed = false
    try {
      withContext(mainDispatcher) { container?.coordinatedSection?.begin() }
      apply()
      val nextPx = withContext(mainDispatcher) { extent?.readNow() }
      withContext(mainDispatcher) {
        if (nextPx != null && container != null && webView != null) {
          val surfacePx = container.coordinatedSection.prepare(nextPx)
          if (surfacePx != null && webView.height < surfacePx) {
            webView.awaitHeightAtLeast(surfacePx, LIVE_SHOW_TIMEOUT)
          }
          webView.awaitVisualState(LIVE_SHOW_TIMEOUT)
          Snapshot.withMutableSnapshot {
            container.coordinatedSection.commit(nextPx)
            live?.release()
          }
        } else {
          webView?.awaitVisualState(LIVE_SHOW_TIMEOUT)
          Snapshot.withMutableSnapshot {
            container?.coordinatedSection?.abort()
            live?.release()
          }
        }
        completed = true
      }
    } finally {
      if (!completed) {
        withContext(NonCancellable + mainDispatcher) {
          container?.coordinatedSection?.abort()
          live?.cancel()
        }
      }
    }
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

  private fun attachWebView(container: PageHeightFrame, webView: WebView?, widthPx: Int) {
    if (webView == null) {
      container.removeAllViews()
    } else if (webView.parent !== container) {
      detachFromParent(webView)
      container.removeAllViews()
      container.sizing = LivePageHeight(container.startHeightPx, liveHeightLimit(widthPx), container.toggles)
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

internal sealed interface PageHeightCommit {
  data class InComposition(val heightPx: Int) : PageHeightCommit
  class InLayout(val readPx: () -> Int) : PageHeightCommit
}

internal fun pageHeightCommit(coordinated: Boolean, heightPx: State<Int>): PageHeightCommit =
  if (coordinated) {
    PageHeightCommit.InComposition(heightPx.value)
  } else {
    PageHeightCommit.InLayout(heightPx::value)
  }

internal fun Modifier.sizedByPage(height: PageHeightCommit): Modifier = layout { measurable, constraints ->
  val frame = measurable.measure(constraints)
  val heightPx = when (height) {
    is PageHeightCommit.InComposition -> height.heightPx
    is PageHeightCommit.InLayout -> height.readPx()
  }
  layout(frame.width, heightPx) { frame.place(0, 0) }
}

private class PageHeightFrame(context: Context) : FrameLayout(context), LivePageSurface {
  var startHeightPx: Int = 0
  override var sizing: LivePageHeight? = null
  private val driver = LiveSectionDriver(this)
  val moving: SectionMoving get() = driver.moving
  var reveal: SectionReveal
    get() = driver.reveal
    set(value) {
      driver.reveal = value
    }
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
  private val frozenOverlay = FrozenOverlay()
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

  override fun freezePicture() {
    val webView = page ?: return
    val bounds = sizing ?: return
    if (frozenOverlay.freeze(webView, width, bounds.current)) invalidate()
  }

  override fun unfreezePicture() {
    if (frozenOverlay.unfreeze()) invalidate()
  }

  override fun dispatchDraw(canvas: Canvas) {
    if (!frozenOverlay.draw(canvas)) super.dispatchDraw(canvas)
  }

  val coordinatedSection = CoordinatedSection()

  inner class CoordinatedSection {
    fun begin() {
      freezePicture()
      sizing?.let { moving.start(it.current) }
    }

    fun prepare(nextPx: Int): Int? {
      val bounds = sizing ?: return null
      bounds.prepareSurface(nextPx)
      requestLayout()
      return bounds.surfaceHeight
    }

    fun commit(nextPx: Int) {
      val bounds = sizing ?: return
      bounds.snapTo(nextPx)
      pageExtentPx = bounds.current
      unfreezePicture()
      resizeBeforeTheListFollows(bounds.current)
      moving.show(bounds.current)
      moving.end()
    }

    fun abort() {
      unfreezePicture()
      moving.end()
    }
  }

  override fun onViewRemoved(child: View) {
    unfreezePicture()
    driver.detach()
    sizing = null
    super.onViewRemoved(child)
  }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val width = MeasureSpec.getSize(widthMeasureSpec)
    val page = getChildAt(0)
    val bounds = sizing
    val pageHeight = if (page == null || bounds == null) {
      startHeightPx
    } else {
      pageExtentPx?.takeUnless { moving.active }?.let(bounds::follow)
      page.measure(exactly(width), exactly(bounds.surfaceHeight))
      driver.shownPx ?: bounds.current
    }
    val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
      MeasureSpec.getSize(heightMeasureSpec)
    } else {
      pageHeight
    }
    setMeasuredDimension(width, height)
    onPageHeight(height)
  }
}

private fun KeyEvent.activatesFocus(): Boolean = when (keyCode) {
  KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER ->
    action == KeyEvent.ACTION_DOWN && repeatCount == 0
  KeyEvent.KEYCODE_SPACE -> action == KeyEvent.ACTION_UP && !isCanceled
  else -> false
}

private class FrozenOverlay {
  private var bitmap: Bitmap? = null

  fun freeze(webView: WebView, hostWidth: Int, shownHeight: Int): Boolean {
    val captureWidth = (hostWidth.takeIf { it > 0 } ?: webView.width).takeIf { it > 0 }
    val captureHeight = shownHeight.coerceAtMost(webView.height).takeIf { it > 0 }
    val valid = bitmap == null && captureWidth != null && captureHeight != null
    if (valid) {
      val captured = createBitmap(captureWidth, captureHeight)
      val canvas = Canvas(captured)
      canvas.translate(0f, -webView.scrollY.toFloat())
      webView.draw(canvas)
      bitmap = captured
    }
    return valid
  }

  fun unfreeze(): Boolean {
    val old = bitmap ?: return false
    bitmap = null
    old.recycle()
    return true
  }

  fun draw(canvas: Canvas): Boolean {
    val current = bitmap ?: return false
    canvas.drawBitmap(current, 0f, 0f, null)
    return true
  }
}

private fun exactly(sizePx: Int): Int = View.MeasureSpec.makeMeasureSpec(sizePx, View.MeasureSpec.EXACTLY)
