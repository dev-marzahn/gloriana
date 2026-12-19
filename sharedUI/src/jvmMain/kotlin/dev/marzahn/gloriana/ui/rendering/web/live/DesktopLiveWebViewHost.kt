package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import dev.marzahn.gloriana.ui.rendering.web.DesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.RawPaintFrame
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.evaluateString
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Component
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import java.awt.event.KeyEvent as AwtKeyEvent

private val LIVE_LOAD_TIMEOUT: Duration = 10.seconds
private val LIVE_PAINT_TIMEOUT: Duration = 5.seconds
private const val PIXELS_PER_SCROLL_UNIT = 40f
private const val PAGE_HEIGHT_EXPRESSION = """
  (() => {
    const root = document.documentElement;
    const body = document.body;
    const overflow = root.scrollHeight > root.clientHeight ? root.scrollHeight : 0;
    const extent = body.getBoundingClientRect().top + window.scrollY + body.scrollHeight;
    return String(Math.ceil(Math.max(root.getBoundingClientRect().height, extent, overflow)));
  })()
"""

internal class WheelDeltaAccumulator(
  private val pixelsPerUnit: Float = PIXELS_PER_SCROLL_UNIT,
) {
  private var remainderPx: Float = 0f

  fun accumulatePixels(deltaUnits: Float): Int {
    if (deltaUnits == 0f || !deltaUnits.isFinite()) return 0
    if (remainderPx != 0f && (remainderPx > 0f) != (deltaUnits > 0f)) {
      remainderPx = 0f
    }
    val total = remainderPx + deltaUnits * pixelsPerUnit
    val whole = total.toInt()
    remainderPx = total - whole
    return whole
  }
}

class DesktopLiveWebViewHost(
  private val pool: WebRendererPool<DesktopWebRenderer>,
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
    val focusRequester = remember { FocusRequester() }
    val session = remember(request) { DesktopLiveSession() }
    val activeRenderer = session.renderer
    val taps = request.rememberSectionTaps(activeRenderer) { evaluateString(it) }
    val frame = session.frame
    val pageHeightPx = frame?.height ?: liveHeightPx(initialHeightPx, request.environment.widthPx)

    DesktopLiveSessionEffect(
      pool = pool,
      request = request,
      initialHeightPx = initialHeightPx,
      onStateChange = onStateChange,
      onLinkTap = onLinkTap,
      session = session,
    )

    Box(
      modifier
        .height(with(LocalDensity.current) { pageHeightPx.toDp() })
        .focusRequester(focusRequester)
        .onFocusChanged { state -> activeRenderer?.browser?.setFocus(state.isFocused) }
        .onKeyEvent { event -> forwardDesktopKeyEvent(activeRenderer, event, taps) }
        .focusable()
        .desktopLivePointerInput(activeRenderer, request.environment.density, focusRequester, taps),
    ) {
      frame?.let { current ->
        Image(
          bitmap = current,
          contentDescription = null,
          contentScale = ContentScale.FillBounds,
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
  }
}

private class DesktopLiveSession {
  var renderer by mutableStateOf<DesktopWebRenderer?>(null)
  var frame by mutableStateOf<ImageBitmap?>(null)
}

@Composable
private fun DesktopLiveSessionEffect(
  pool: WebRendererPool<DesktopWebRenderer>,
  request: LiveWebRequest,
  initialHeightPx: Int,
  onStateChange: (LiveWebState) -> Unit,
  onLinkTap: (String) -> Unit,
  session: DesktopLiveSession,
) {
  val latestStateChange by rememberUpdatedState(onStateChange)
  val latestLinkTap by rememberUpdatedState(onLinkTap)
  val scope = rememberCoroutineScope()

  LaunchedEffect(request) {
    val viewport = LiveViewportSize(request.environment, initialHeightPx)
    val frames = Channel<RawPaintFrame>(Channel.CONFLATED)
    var followJob: Job? = null
    runPooledLiveSession(
      pool = pool,
      dark = request.environment.theme.dark,
      prepare = { renderer ->
        withContext(Dispatchers.IO) { viewport.applyTo(renderer) }
        renderer.setLiveFrameSink { frames.trySend(it) }
      },
      loadAndAwait = { renderer ->
        val initial = loadInitialDesktopFrame(renderer, request, viewport) { url ->
          scope.launch { latestLinkTap(url) }
        }
        session.frame = initial
        initial != null
      },
      onReady = { renderer ->
        session.renderer = renderer
        if (renderer != null) {
          followJob = launch(Dispatchers.IO) {
            for (raw in frames) {
              if (viewport.matches(raw) && !viewport.followPage(renderer)) session.frame = raw.toImageBitmap()
            }
          }
        }
      },
      onCleanup = { renderer ->
        followJob?.cancelAndJoin()
        renderer.setLiveFrameSink(null)
        frames.close()
        withContext(Dispatchers.IO) { renderer.browser.setFocus(false) }
      },
      onStateChange = { latestStateChange(it) },
      releasePolicy = LiveReleasePolicy.Reuse,
    )
  }
}

private class LiveViewportSize(environment: SnapshotEnvironment, initialHeightPx: Int) {
  private val density = environment.density
  private val logicalWidth = ceil(environment.widthPx / density).toInt().coerceAtLeast(1)
  private val widthPx = environment.widthPx
  private val surfaceWidth = ceil(logicalWidth * density).toInt()
  private val sizing = LivePageHeight(
    initial = ceil(initialHeightPx / density).toInt(),
    limit = (liveHeightLimit(surfaceWidth) / density).toInt().coerceAtLeast(1),
  )
  private val logicalHeight get() = sizing.current
  private val heightPx get() = ceil(logicalHeight * density).toInt()

  fun matches(raw: RawPaintFrame): Boolean = raw.widthPx in widthPx..surfaceWidth && raw.heightPx == heightPx

  fun applyTo(renderer: DesktopWebRenderer) {
    renderer.configureViewport(logicalWidth, logicalHeight, density)
  }

  suspend fun followPage(renderer: DesktopWebRenderer): Boolean {
    val pageHeight = renderer.measurePageHeightCss()
    if (pageHeight == null || !sizing.follow(pageHeight)) return false
    applyTo(renderer)
    renderer.browser.invalidate()
    return true
  }

  suspend fun capturePaint(renderer: DesktopWebRenderer): ImageBitmap? = renderer.capturePaint(
    logicalWidth = logicalWidth,
    logicalHeight = logicalHeight,
    density = density,
    expectedWidthPx = widthPx,
    expectedHeightPx = heightPx,
    timeout = LIVE_PAINT_TIMEOUT,
  )?.bitmap
}

private suspend fun DesktopWebRenderer.measurePageHeightCss(): Int? =
  evaluateString(PAGE_HEIGHT_EXPRESSION)?.toIntOrNull()?.takeIf { it > 0 }

private suspend fun loadInitialDesktopFrame(
  renderer: DesktopWebRenderer,
  request: LiveWebRequest,
  viewport: LiveViewportSize,
  onLinkTap: (String) -> Unit,
): ImageBitmap? = withContext(Dispatchers.IO) {
  val loaded = renderer.loadAndAwaitFinished(
    page = request.page,
    javaScriptRequested = request.javaScriptRequested,
    timeout = LIVE_LOAD_TIMEOUT,
    onLinkTap = onLinkTap,
  )
  if (loaded) {
    viewport.followPage(renderer)
    viewport.capturePaint(renderer)
  } else {
    null
  }
}

private val SyntheticAwtComponent: Component = object : Component() {}

private fun Modifier.desktopLivePointerInput(
  renderer: DesktopWebRenderer?,
  density: Float,
  focusRequester: FocusRequester,
  taps: SectionTaps?,
): Modifier {
  if (renderer == null) return this
  return pointerInput(renderer, density, taps) {
    var primaryDown = false
    val wheelAccumulator = WheelDeltaAccumulator()
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull()
        if (!event.buttons.isSecondaryPressed && change != null) {
          when (event.type) {
            PointerEventType.Press -> taps?.start(change.position, change.uptimeMillis)
            PointerEventType.Release -> taps?.finish(change.position, change.uptimeMillis)
            PointerEventType.Move -> taps?.move(change.position)
            else -> taps?.cancel()
          }
          val x = (change.position.x / density).roundToInt().coerceAtLeast(0)
          val y = (change.position.y / density).roundToInt().coerceAtLeast(0)
          primaryDown = if (event.type == PointerEventType.Scroll) {
            forwardScrollEvent(renderer, wheelAccumulator, change, x, y)
            primaryDown
          } else {
            forwardMouseEvent(renderer, focusRequester, event, change, x, y, primaryDown)
          }
        }
      }
    }
  }
}

private fun forwardScrollEvent(
  renderer: DesktopWebRenderer,
  wheelAccumulator: WheelDeltaAccumulator,
  change: PointerInputChange,
  x: Int,
  y: Int,
) {
  val pixels = wheelAccumulator.accumulatePixels(change.scrollDelta.y)
  if (pixels == 0) return
  val wheel = MouseWheelEvent(
    SyntheticAwtComponent,
    MouseEvent.MOUSE_WHEEL,
    change.uptimeMillis,
    0,
    x,
    y,
    0,
    false,
    MouseWheelEvent.WHEEL_UNIT_SCROLL,
    1,
    -pixels,
  )
  renderer.browser.sendMouseWheelEvent(wheel)
}

private fun forwardMouseEvent(
  renderer: DesktopWebRenderer,
  focusRequester: FocusRequester,
  event: PointerEvent,
  change: PointerInputChange,
  x: Int,
  y: Int,
  wasPrimaryDown: Boolean,
): Boolean {
  val mouseEvent = toAwtMouseEvent(event, x, y, change.uptimeMillis, wasPrimaryDown)
  val nextPrimaryDown = when (event.type) {
    PointerEventType.Press -> {
      focusRequester.requestFocus()
      renderer.browser.setFocus(true)
      val move = syntheticMouseEvent(MouseEvent.MOUSE_MOVED, change.uptimeMillis, 0, x, y, 0, MouseEvent.NOBUTTON)
      renderer.browser.sendMouseEvent(move)
      change.consume()
      true
    }
    PointerEventType.Release -> {
      if (wasPrimaryDown) change.consume()
      false
    }
    else -> wasPrimaryDown
  }
  mouseEvent?.let { renderer.browser.sendMouseEvent(it) }
  return nextPrimaryDown
}

private fun toAwtMouseEvent(
  event: PointerEvent,
  x: Int,
  y: Int,
  uptimeMillis: Long,
  wasPrimaryDown: Boolean,
): MouseEvent? = when (event.type) {
  PointerEventType.Press -> syntheticMouseEvent(
    MouseEvent.MOUSE_PRESSED,
    uptimeMillis,
    InputEvent.BUTTON1_DOWN_MASK,
    x,
    y,
    1,
    MouseEvent.BUTTON1,
  )
  PointerEventType.Release -> if (wasPrimaryDown) {
    syntheticMouseEvent(MouseEvent.MOUSE_RELEASED, uptimeMillis, 0, x, y, 1, MouseEvent.BUTTON1)
  } else {
    null
  }
  PointerEventType.Move -> syntheticMouseEvent(
    MouseEvent.MOUSE_MOVED,
    uptimeMillis,
    if (event.buttons.isPrimaryPressed) InputEvent.BUTTON1_DOWN_MASK else 0,
    x,
    y,
    0,
    MouseEvent.NOBUTTON,
  )
  PointerEventType.Enter -> syntheticMouseEvent(MouseEvent.MOUSE_ENTERED, uptimeMillis, 0, x, y, 0, MouseEvent.NOBUTTON)
  PointerEventType.Exit -> syntheticMouseEvent(MouseEvent.MOUSE_EXITED, uptimeMillis, 0, x, y, 0, MouseEvent.NOBUTTON)
  else -> null
}

private fun syntheticMouseEvent(
  id: Int,
  uptimeMillis: Long,
  modifiers: Int,
  x: Int,
  y: Int,
  clickCount: Int,
  button: Int,
): MouseEvent = MouseEvent(SyntheticAwtComponent, id, uptimeMillis, modifiers, x, y, clickCount, false, button)

private fun forwardDesktopKeyEvent(renderer: DesktopWebRenderer?, event: KeyEvent, taps: SectionTaps?): Boolean {
  val nativeEvent = event.nativeKeyEvent as? AwtKeyEvent
  val isNavigationEscape = event.key == Key.Tab || event.key == Key.Escape
  val handled = nativeEvent != null && renderer != null && !isNavigationEscape
  if (handled) {
    val enter = nativeEvent.keyCode == AwtKeyEvent.VK_ENTER && nativeEvent.id == AwtKeyEvent.KEY_PRESSED
    val space = nativeEvent.keyCode == AwtKeyEvent.VK_SPACE && nativeEvent.id == AwtKeyEvent.KEY_RELEASED
    if (enter || space) taps?.activateFocused()
    renderer.browser.sendKeyEvent(nativeEvent)
  }
  return handled
}
