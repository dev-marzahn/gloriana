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
import androidx.compose.runtime.snapshots.Snapshot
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
import dev.marzahn.gloriana.ui.rendering.web.LiveReveal
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.RawPaintFrame
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.evaluateString
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withTimeoutOrNull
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
    val anchor = LocalSectionMoveAnchor.current
    val coordinated = anchor.reveal.coordinated && request.sectionToggles?.easing == null
    val onApply: (suspend (LiveReveal?, suspend () -> Unit) -> Unit)? = if (coordinated) {
      { live, apply -> applyCoordinatedDesktop(live, session, apply) }
    } else {
      null
    }
    val taps = request.rememberSectionTaps(activeRenderer, TapTargeting.UnderThePointer, onApply) { evaluateString(it) }
    val heldKeys = remember(activeRenderer) { HeldKeys<AwtKeyEvent> { activeRenderer?.browser?.sendKeyEvent(it) } }
    val frame = session.frame
    val pageHeightPx = frame?.height ?: liveHeightPx(initialHeightPx, request.environment.widthPx)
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
          activeRenderer, request.environment.density, focusRequester, taps,
          onTap, coordinated, moveScope, onPressSample,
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

internal suspend fun applyCoordinatedDesktop(
  live: LiveReveal?,
  session: DesktopLiveSession,
  apply: suspend () -> Unit,
  paintTimeout: Duration = LIVE_PAINT_TIMEOUT,
) {
  var stage: DesktopLiveSession.CoordinatedStage? = null
  try {
    stage = session.beginCoordinatedPaint()
    apply()
    stage.markApplied()
    session.repaintForCoordinatedUpdate()
    val bitmap = withTimeoutOrNull(paintTimeout) { stage.ready.await() }
    session.commitCoordinatedPaint(stage, bitmap)
    live?.release()
    Snapshot.sendApplyNotifications()
  } finally {
    stage?.let { session.cancelCoordinatedPaint(it) }
    live?.cancel()
  }
}

internal class DesktopLiveSession(
  private val clock: TimeSource = TimeSource.Monotonic,
  private val onFramePainted: () -> Unit = {},
) {
  private class Drawing(val frame: ImageBitmap?, val settled: Boolean)

  internal class CoordinatedStage {
    val applied = CompletableDeferred<Unit>()
    val ready = CompletableDeferred<ImageBitmap?>()

    fun markApplied() {
      applied.complete(Unit)
    }
  }

  private sealed interface LastTap {
    class Pending : LastTap

    class AwaitingToggle(val opens: Boolean, val decidedAt: TimeMark) : LastTap

    data object Shown : LastTap
  }

  var renderer by mutableStateOf<DesktopWebRenderer?>(null)
  internal var onCoordinatedRepaint: (() -> Unit)? = null
  private var drawing by mutableStateOf(Drawing(frame = null, settled = true))
  private val lock = Any()
  private var lastTap: LastTap = LastTap.Shown
  private var staged: CoordinatedStage? = null

  val frame: ImageBitmap? get() = drawing.frame
  val settled: Boolean get() = drawing.settled
  val isStaging: Boolean get() = synchronized(lock) { staged != null }
  val needsRecheck: Boolean
    get() = synchronized(lock) { !drawing.settled && (staged == null || staged?.applied?.isCompleted == true) }

  fun appliedStage(): CoordinatedStage? = synchronized(lock) {
    staged?.takeIf { it.applied.isCompleted }
  }

  fun beginCoordinatedPaint(): CoordinatedStage = synchronized(lock) {
    staged?.ready?.complete(null)
    drawing = Drawing(drawing.frame, settled = false)
    CoordinatedStage().also { staged = it }
  }

  fun repaintForCoordinatedUpdate() {
    onCoordinatedRepaint?.invoke()
  }

  fun commitCoordinatedPaint(stage: CoordinatedStage, bitmap: ImageBitmap?) {
    val painted = synchronized(lock) {
      if (staged !== stage) return@synchronized false
      staged = null
      if (bitmap != null) {
        lastTap = LastTap.Shown
        drawing = Drawing(bitmap, settled = true)
        true
      } else {
        drawing = Drawing(drawing.frame, settled = false)
        false
      }
    }
    if (painted) onFramePainted()
  }

  fun cancelCoordinatedPaint(stage: CoordinatedStage) = synchronized(lock) {
    if (staged === stage) {
      staged = null
      stage.ready.complete(null)
    }
  }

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

  fun drawn(
    shown: ImageBitmap?,
    resized: Boolean,
    lastTapShown: Boolean,
    forStage: CoordinatedStage? = null,
  ) {
    val painted = synchronized(lock) {
      val activeStage = staged
      if (activeStage != null) {
        if (activeStage === forStage && !resized && shown != null) {
          activeStage.ready.complete(shown)
        }
        return@synchronized false
      }
      drawing = Drawing(shown ?: drawing.frame, settled = !resized && lastTapShown && lastTap is LastTap.Shown)
      shown != null
    }
    if (painted) onFramePainted()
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
    val frames = Channel<ReceivedFrame>(Channel.CONFLATED)
    val repaintRequests = Channel<Unit>(Channel.CONFLATED)
    var followJob: Job? = null
    runPooledLiveSession(
      pool = pool,
      dark = request.environment.theme.dark,
      prepare = { renderer ->
        withContext(Dispatchers.IO) { viewport.applyTo(renderer::configureViewport) }
        renderer.setLiveFrameSink { raw -> frames.trySend(ReceivedFrame(raw, session.appliedStage())) }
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
          session.onCoordinatedRepaint = { repaintRequests.trySend(Unit) }
          followJob = launch(Dispatchers.IO) {
            LiveFrameFollower(
              viewport = viewport,
              session = session,
              evaluate = renderer::evaluateString,
              configureViewport = renderer::configureViewport,
              invalidate = renderer.browser::invalidate,
            ).follow(frames, repaintRequests)
          }
        }
      },
      onCleanup = { renderer ->
        session.onCoordinatedRepaint = null
        followJob?.cancelAndJoin()
        renderer.setLiveFrameSink(null)
        frames.close()
        repaintRequests.close()
        withContext(Dispatchers.IO) { renderer.browser.setFocus(false) }
      },
      onStateChange = { latestStateChange(it) },
      releasePolicy = LiveReleasePolicy.Reuse,
    )
  }
}

internal class ReceivedFrame(
  val raw: RawPaintFrame,
  val forStage: DesktopLiveSession.CoordinatedStage?,
)

internal class LiveFrameFollower(
  private val viewport: LiveViewportSize,
  private val session: DesktopLiveSession,
  private val evaluate: suspend (String) -> String?,
  private val configureViewport: (Int, Int, Float) -> Unit,
  private val invalidate: () -> Unit,
) {
  private sealed interface FollowEvent {
    data class Repaint(val closed: Boolean) : FollowEvent

    data class Frame(val result: ChannelResult<ReceivedFrame>) : FollowEvent

    data object Recheck : FollowEvent
  }

  private val hold = ResizedFrameHold()

  @OptIn(ExperimentalCoroutinesApi::class)
  suspend fun follow(
    frames: ReceiveChannel<ReceivedFrame>,
    repaintRequests: ReceiveChannel<Unit>,
  ) {
    while (true) {
      val event = select<FollowEvent> {
        repaintRequests.onReceiveCatching { FollowEvent.Repaint(it.isClosed) }
        frames.onReceiveCatching { FollowEvent.Frame(it) }
        onTimeout(UNSETTLED_FRAME_RECHECK) { FollowEvent.Recheck }
      }
      when (event) {
        is FollowEvent.Repaint -> if (event.closed) return else repaintAtPageHeight()
        is FollowEvent.Frame -> {
          if (event.result.isClosed) return
          show(event.result.getOrThrow())
        }
        FollowEvent.Recheck -> if (session.needsRecheck) repaintAtPageHeight()
      }
    }
  }

  private suspend fun show(received: ReceivedFrame) {
    val raw = received.raw
    val stage = received.forStage
    val lastTapShown = session.showsLastTap(evaluate)
    if (viewport.matches(raw)) {
      val resized = followPage()
      val bitmap = if (session.isStaging) {
        if (!resized) raw.toImageBitmap() else null
      } else {
        raw.takeIf { hold.shows(resized) }?.toImageBitmap()
      }
      session.drawn(shown = bitmap, resized = resized, lastTapShown = lastTapShown, forStage = stage)
    } else {
      session.drawn(shown = null, resized = true, lastTapShown = lastTapShown, forStage = stage)
    }
  }

  private suspend fun repaintAtPageHeight() {
    if (!followPage()) invalidate()
  }

  private suspend fun followPage(): Boolean = viewport.followPage(
    measurePageHeightCss = { PageExtent.wholeCssPx(evaluate(PageExtent.READ)) },
    configureViewport = configureViewport,
    invalidate = invalidate,
  )
}

internal class ResizedFrameHold {
  private var holding = false

  fun shows(resized: Boolean): Boolean {
    val shows = !resized || holding
    holding = resized && !holding
    return shows
  }
}

internal class LiveViewportSize(environment: SnapshotEnvironment, initialHeightPx: Int, toggles: SectionToggles?) {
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

  fun applyTo(configureViewport: (Int, Int, Float) -> Unit) {
    configureViewport(logicalWidth, logicalHeight, density)
  }

  suspend fun followPage(
    measurePageHeightCss: suspend () -> Int?,
    configureViewport: (Int, Int, Float) -> Unit,
    invalidate: () -> Unit,
  ): Boolean {
    val pageHeight = measurePageHeightCss()
    if (pageHeight == null || !sizing.follow(pageHeight)) return false
    applyTo(configureViewport)
    invalidate()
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
    viewport.followPage(
      measurePageHeightCss = { PageExtent.wholeCssPx(renderer.evaluateString(PageExtent.READ)) },
      configureViewport = renderer::configureViewport,
      invalidate = renderer.browser::invalidate,
    )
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
  coordinated: Boolean,
  scope: CoroutineScope,
  onPressSample: (Deferred<String?>) -> Unit,
): Modifier {
  if (renderer == null) return this
  return pointerInput(renderer, density, taps, onTap, coordinated, scope, onPressSample) {
    var primaryDown = false
    val releases = DesktopReleaseCoordinator(renderer.browser::sendMouseEvent, onTap, coordinated, scope)
    val wheelAccumulator = WheelDeltaAccumulator()
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull()
        if (!event.buttons.isSecondaryPressed && change != null) {
          val x = (change.position.x / density).roundToInt().coerceAtLeast(0)
          val y = (change.position.y / density).roundToInt().coerceAtLeast(0)
          if (event.type == PointerEventType.Release) {
            val tap = taps?.finish(change.position, change.uptimeMillis)
            if (tap != null) {
              val wasDown = primaryDown
              if (wasDown) change.consume()
              primaryDown = false
              releases.handle(tap, wasDown, x, y, change.uptimeMillis)
              continue
            }
          } else {
            when (event.type) {
              PointerEventType.Press -> {
                releases.flush()
                taps?.start(change.position, change.uptimeMillis)?.let(onPressSample)
              }
              PointerEventType.Move -> taps?.move(change.position)
              else -> taps?.cancel()
            }
          }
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

internal class DesktopReleaseCoordinator(
  private val sendMouseEvent: (MouseEvent) -> Unit,
  private val onTap: (SectionTap) -> Unit,
  private val coordinated: Boolean,
  private val scope: CoroutineScope,
) {
  private class PendingRelease(
    val tap: SectionTap,
    val wasDown: Boolean,
    val x: Int,
    val y: Int,
    val uptime: Long,
    var flushedUndecided: Boolean = false,
  )

  private var pending: PendingRelease? = null

  fun flush() {
    val held = pending ?: return
    if (held.tap.decided) {
      settlePending(held, held.tap.section)
    } else {
      pending = null
      held.flushedUndecided = true
      cancelNativePress(held)
    }
  }

  fun handle(tap: SectionTap, wasDown: Boolean, x: Int, y: Int, uptime: Long) {
    val release = PendingRelease(tap, wasDown, x, y, uptime)
    when {
      !coordinated -> releaseToPage(release)
      tap.decided -> settle(release, tap.section)
      else -> {
        pending = release
        scope.launch {
          val hit = tap.awaitDecided()
          if (release.flushedUndecided) {
            if (hit != null) coordinate(release)
          } else {
            settlePending(release, hit)
          }
        }
      }
    }
  }

  private fun settlePending(release: PendingRelease, hit: SectionHit?) {
    if (pending !== release) return
    pending = null
    settle(release, hit)
  }

  private fun settle(release: PendingRelease, hit: SectionHit?) {
    if (hit != null) cancelPressedAndCoordinate(release) else releaseToPage(release)
  }

  private fun releaseToPage(release: PendingRelease) {
    if (release.wasDown) {
      sendMouseEvent(
        syntheticMouseEvent(MouseEvent.MOUSE_RELEASED, release.uptime, 0, release.x, release.y, 1, MouseEvent.BUTTON1),
      )
    }
    release.tap.commitNative()
    onTap(release.tap)
  }

  private fun cancelPressedAndCoordinate(release: PendingRelease) {
    cancelNativePress(release)
    coordinate(release)
  }

  private fun cancelNativePress(release: PendingRelease) {
    if (release.wasDown) {
      sendMouseEvent(
        syntheticMouseEvent(MouseEvent.MOUSE_EXITED, release.uptime, 0, release.x, release.y, 0, MouseEvent.NOBUTTON),
      )
      sendMouseEvent(
        syntheticMouseEvent(MouseEvent.MOUSE_RELEASED, release.uptime, 0, -1, -1, 1, MouseEvent.BUTTON1),
      )
    }
  }

  private fun coordinate(release: PendingRelease) {
    onTap(release.tap)
    release.tap.commitCoordinated()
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
