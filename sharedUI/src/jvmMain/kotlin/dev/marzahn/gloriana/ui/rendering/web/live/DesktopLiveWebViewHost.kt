package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.RawPaintFrame
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.evaluateString
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ChannelResult
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.awt.Component
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import java.awt.event.KeyEvent as AwtKeyEvent

private val LIVE_LOAD_TIMEOUT: Duration = 10.seconds
private val LIVE_PAINT_TIMEOUT: Duration = 5.seconds
private val UNSETTLED_FRAME_RECHECK: Duration = 150.milliseconds
private val LIVE_TOGGLE_PATIENCE: Duration = 5.seconds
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

class DesktopLiveWebViewHost internal constructor(
  private val pool: WebRendererPool<DesktopWebRenderer>,
  private val onPressSample: (Deferred<String?>) -> Unit,
  private val onFramePainted: () -> Unit = {},
) : LiveWebViewHost {
  constructor(pool: WebRendererPool<DesktopWebRenderer>) : this(pool, onPressSample = {}, onFramePainted = {})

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
    val session = remember(request) { DesktopLiveSession(onFramePainted = onFramePainted) }
    val activeRenderer = session.renderer
    val taps = request.rememberSectionTaps(activeRenderer, TapTargeting.UnderThePointer) { script ->
      evaluateString(script)
    }
    val heldKeys = remember(activeRenderer) { HeldKeys<AwtKeyEvent> { activeRenderer?.browser?.sendKeyEvent(it) } }
    val frame = session.frame
    val pageHeightPx = frame?.height ?: liveHeightPx(initialHeightPx, request.environment.widthPx)
    val anchor = LocalSectionMoveAnchor.current
    val shownHeightPx by rememberUpdatedState(pageHeightPx)
    val moving = remember(request) { SectionMoving() }
    val moveScope = rememberCoroutineScope()
    val deadlines = request.sectionToggles.moveDeadlines
    val onTap = remember(moving, moveScope, session) {
      moving.onTap(moveScope, deadlines, pageTapped = session::tapped) { shownHeightPx }
    }
    val settled = session.settled
    DisposableEffect(moving) { onDispose(moving::end) }
    SideEffect {
      moving.anchor = anchor
      moving.show(pageHeightPx)
      if (settled) moving.endOnceMoved()
    }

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
        .onKeyEvent { event -> forwardDesktopKeyEvent(activeRenderer, event, taps, heldKeys) }
        .focusable()
        .desktopLivePointerInput(
          activeRenderer,
          request.environment.density,
          focusRequester,
          taps,
          onTap,
          onPressSample,
        ),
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

internal class DesktopLiveSession(
  private val clock: TimeSource = TimeSource.Monotonic,
  private val onFramePainted: () -> Unit = {},
) {
  private class Drawing(val frame: ImageBitmap?, val settled: Boolean)

  private sealed interface LastTap {
    class Pending : LastTap

    class AwaitingToggle(val opens: Boolean, val decidedAt: TimeMark) : LastTap

    data object Shown : LastTap
  }

  var renderer by mutableStateOf<DesktopWebRenderer?>(null)
  private var drawing by mutableStateOf(Drawing(frame = null, settled = true))
  private val lock = Any()
  private var lastTap: LastTap = LastTap.Shown

  val frame: ImageBitmap? get() = drawing.frame
  val settled: Boolean get() = drawing.settled

  fun loaded(initial: ImageBitmap?) = synchronized(lock) {
    drawing = Drawing(initial, drawing.settled)
  }

  fun tapped(tap: SectionTap) {
    val pending = LastTap.Pending()
    synchronized(lock) {
      lastTap = pending
      drawing = Drawing(drawing.frame, settled = false)
    }
    tap.whenDecided { decided(pending, tap.section) }
  }

  private fun decided(pending: LastTap.Pending, hit: SectionHit?) = synchronized(lock) {
    if (lastTap !== pending) return@synchronized
    lastTap = if (hit == null) LastTap.Shown else LastTap.AwaitingToggle(opens = !hit.open, decidedAt = clock.markNow())
  }

  suspend fun showsLastTap(evaluate: suspend (String) -> String?): Boolean {
    val toggle = synchronized(lock) { lastTap as? LastTap.AwaitingToggle ?: return lastTap is LastTap.Shown }
    val shown = toggle.decidedAt.elapsedNow() >= LIVE_TOGGLE_PATIENCE ||
      evaluate(SectionTapScripts.showsTapped(toggle.opens)) == true.toString()
    return synchronized(lock) {
      if (shown && lastTap === toggle) lastTap = LastTap.Shown
      lastTap is LastTap.Shown
    }
  }

  fun drawn(shown: ImageBitmap?, resized: Boolean, lastTapShown: Boolean) {
    synchronized(lock) {
      drawing = Drawing(shown ?: drawing.frame, settled = !resized && lastTapShown && lastTap is LastTap.Shown)
    }
    if (shown != null) onFramePainted()
  }
}

internal fun SectionMoving.onTap(
  scope: CoroutineScope,
  deadlines: MoveDeadlines,
  wait: suspend (Duration) -> Unit = ::waitInRealTime,
  pageTapped: (SectionTap) -> Unit = {},
  shownHeightPx: () -> Int,
): (SectionTap) -> Unit = { tap ->
  pageTapped(tap)
  val move = start(shownHeightPx())
  tap.whenDecided { if (tap.section == null) move.end() }
  scope.launch { deadlines.endInTime(move, wait) }
}

private suspend fun waitInRealTime(duration: Duration) = withContext(Dispatchers.Default) { delay(duration) }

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
    val viewport = LiveViewportSize(request.environment, initialHeightPx, request.sectionToggles)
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
        session.loaded(initial)
        initial != null
      },
      onReady = { renderer ->
        session.renderer = renderer
        if (renderer != null) {
          followJob = launch(Dispatchers.IO) { LiveFrameFollower(renderer, viewport, session).follow(frames) }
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

private class LiveFrameFollower(
  private val renderer: DesktopWebRenderer,
  private val viewport: LiveViewportSize,
  private val session: DesktopLiveSession,
) {
  private val hold = ResizedFrameHold()

  @OptIn(ExperimentalCoroutinesApi::class)
  suspend fun follow(frames: ReceiveChannel<RawPaintFrame>) {
    while (true) {
      val next = select<ChannelResult<RawPaintFrame>?> {
        frames.onReceiveCatching { it }
        onTimeout(UNSETTLED_FRAME_RECHECK) { null }
      }
      when {
        next == null -> if (!session.settled) repaintAtPageHeight()
        next.isClosed -> return
        else -> show(next.getOrThrow())
      }
    }
  }

  private suspend fun show(raw: RawPaintFrame) {
    val lastTapShown = session.showsLastTap { renderer.evaluateString(it) }
    if (viewport.matches(raw)) {
      val resized = viewport.followPage(renderer)
      session.drawn(shown = raw.takeIf { hold.shows(resized) }?.toImageBitmap(), resized, lastTapShown)
    } else {
      session.drawn(shown = null, resized = true, lastTapShown)
    }
  }

  private suspend fun repaintAtPageHeight() {
    if (!viewport.followPage(renderer)) renderer.browser.invalidate()
  }
}

internal class ResizedFrameHold {
  private var holding = false

  fun shows(resized: Boolean): Boolean {
    val shows = !resized || holding
    holding = resized && !holding
    return shows
  }
}

private class LiveViewportSize(environment: SnapshotEnvironment, initialHeightPx: Int, toggles: SectionToggles?) {
  private val density = environment.density
  private val logicalWidth = ceil(environment.widthPx / density).toInt().coerceAtLeast(1)
  private val widthPx = environment.widthPx
  private val surfaceWidth = ceil(logicalWidth * density).toInt()
  private val sizing = LivePageHeight(
    initial = ceil(initialHeightPx / density).toInt(),
    limit = (liveHeightLimit(surfaceWidth) / density).toInt().coerceAtLeast(1),
    toggles = toggles,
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
  PageExtent.wholeCssPx(evaluateString(PageExtent.READ))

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
  onTap: (SectionTap) -> Unit,
  onPressSample: (Deferred<String?>) -> Unit,
): Modifier {
  if (renderer == null) return this
  return pointerInput(renderer, density, taps, onTap, onPressSample) {
    var primaryDown = false
    val wheelAccumulator = WheelDeltaAccumulator()
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull()
        if (!event.buttons.isSecondaryPressed && change != null) {
          when (event.type) {
            PointerEventType.Press -> taps?.start(change.position, change.uptimeMillis)?.let(onPressSample)
            PointerEventType.Release -> taps?.finish(change.position, change.uptimeMillis)?.let(onTap)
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
