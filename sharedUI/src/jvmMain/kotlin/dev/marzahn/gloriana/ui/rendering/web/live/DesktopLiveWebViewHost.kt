package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import dev.marzahn.gloriana.ui.rendering.web.DesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.RawPaintFrame
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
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
    heightPx: Int,
    onStateChange: (LiveWebState) -> Unit,
    onLinkTap: (String) -> Unit,
    modifier: Modifier,
  ) {
    val focusRequester = remember { FocusRequester() }
    val liveFrames = remember { MutableStateFlow<ImageBitmap?>(null) }
    val frame by liveFrames.collectAsState()
    var activeRenderer by remember { mutableStateOf<DesktopWebRenderer?>(null) }

    DesktopLiveSessionEffect(
      pool = pool,
      request = request,
      heightPx = heightPx,
      onStateChange = onStateChange,
      onLinkTap = onLinkTap,
      onFrame = { liveFrames.value = it },
      onClearFrame = { liveFrames.value = null },
      onReady = { renderer -> activeRenderer = renderer },
    )

    Box(
      modifier
        .focusRequester(focusRequester)
        .onFocusChanged { state -> activeRenderer?.browser?.setFocus(state.isFocused) }
        .focusable()
        .desktopLivePointerInput(activeRenderer, request.environment.density, focusRequester)
        .onKeyEvent { event -> forwardDesktopKeyEvent(activeRenderer, event) },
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

@Composable
private fun DesktopLiveSessionEffect(
  pool: WebRendererPool<DesktopWebRenderer>,
  request: LiveWebRequest,
  heightPx: Int,
  onStateChange: (LiveWebState) -> Unit,
  onLinkTap: (String) -> Unit,
  onFrame: (ImageBitmap) -> Unit,
  onClearFrame: () -> Unit,
  onReady: (DesktopWebRenderer?) -> Unit,
) {
  val latestStateChange by rememberUpdatedState(onStateChange)
  val latestLinkTap by rememberUpdatedState(onLinkTap)
  val latestFrame by rememberUpdatedState(onFrame)
  val latestClearFrame by rememberUpdatedState(onClearFrame)
  val latestReady by rememberUpdatedState(onReady)
  val scope = rememberCoroutineScope()
  val density = request.environment.density
  val logicalWidth = ceil(request.environment.widthPx / density).toInt().coerceAtLeast(1)
  val logicalHeight = ceil(heightPx.coerceAtLeast(1) / density).toInt().coerceAtLeast(1)

  LaunchedEffect(request, heightPx) {
    val rawFrames = Channel<RawPaintFrame>(Channel.CONFLATED)
    val decodeJob = launch(Dispatchers.Default) {
      for (raw in rawFrames) latestFrame(raw.toImageBitmap())
    }
    try {
      runPooledLiveSession(
        pool = pool,
        dark = request.environment.theme.dark,
        prepare = { renderer ->
          withContext(Dispatchers.IO) {
            renderer.configureViewport(logicalWidth, logicalHeight, density)
            renderer.setLiveFrameSink { raw -> rawFrames.trySend(raw) }
          }
        },
        loadAndAwait = { renderer ->
          val initial = loadInitialDesktopFrame(
            renderer = renderer,
            request = request,
            logicalWidth = logicalWidth,
            logicalHeight = logicalHeight,
            heightPx = heightPx,
            onLinkTap = { url -> scope.launch { latestLinkTap(url) } },
          )
          initial?.let { latestFrame(it) } != null
        },
        onReady = { latestReady(it) },
        onCleanup = { renderer ->
          renderer.setLiveFrameSink(null)
          withContext(Dispatchers.IO) { renderer.browser.setFocus(false) }
        },
        onStateChange = { latestStateChange(it) },
        releasePolicy = LiveReleasePolicy.Reuse,
      )
    } finally {
      rawFrames.close()
      decodeJob.cancel()
      withContext(NonCancellable) {
        decodeJob.join()
        latestClearFrame()
      }
    }
  }
}

private suspend fun loadInitialDesktopFrame(
  renderer: DesktopWebRenderer,
  request: LiveWebRequest,
  logicalWidth: Int,
  logicalHeight: Int,
  heightPx: Int,
  onLinkTap: (String) -> Unit,
): ImageBitmap? = withContext(Dispatchers.IO) {
  val loaded = renderer.loadAndAwaitFinished(
    page = request.page,
    javaScriptRequested = request.javaScriptRequested,
    timeout = LIVE_LOAD_TIMEOUT,
    onLinkTap = onLinkTap,
  )
  if (!loaded) {
    null
  } else {
    renderer.capturePaint(
      logicalWidth = logicalWidth,
      logicalHeight = logicalHeight,
      density = request.environment.density,
      expectedWidthPx = request.environment.widthPx,
      expectedHeightPx = heightPx.coerceAtLeast(1),
      timeout = LIVE_PAINT_TIMEOUT,
    )?.bitmap
  }
}

private val SyntheticAwtComponent: Component = object : Component() {}

private fun Modifier.desktopLivePointerInput(
  renderer: DesktopWebRenderer?,
  density: Float,
  focusRequester: FocusRequester,
): Modifier {
  if (renderer == null) return this
  return pointerInput(renderer, density) {
    var primaryDown = false
    val wheelAccumulator = WheelDeltaAccumulator()
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull()
        if (!event.buttons.isSecondaryPressed && change != null) {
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

private fun forwardDesktopKeyEvent(renderer: DesktopWebRenderer?, event: KeyEvent): Boolean {
  val nativeEvent = event.nativeKeyEvent as? AwtKeyEvent
  val isNavigationEscape = event.key == Key.Tab || event.key == Key.Escape
  val handled = nativeEvent != null && renderer != null && !isNavigationEscape
  if (handled) {
    renderer.browser.sendKeyEvent(nativeEvent)
  }
  return handled
}
