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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.marzahn.gloriana.ui.rendering.web.DesktopViewport
import dev.marzahn.gloriana.ui.rendering.web.DesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.LiveReveal
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.RawPaintFrame
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.capturePaint
import dev.marzahn.gloriana.ui.rendering.web.evaluateOnceInPageOrNull
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ChannelResult
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.cef.browser.CefBrowser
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
internal val LIVE_TOGGLE_PATIENCE: Duration = 5.seconds
private const val MAX_PAGE_REREADS = 4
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
    val taps = request.rememberDesktopSectionTaps(session, coordinated)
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
      moving.showDrawn(pageHeightPx, settled)
    }

    DesktopLiveSessionEffect(
      pool = pool,
      request = request,
      initialHeightPx = initialHeightPx,
      onStateChange = onStateChange,
      onLinkTap = onLinkTap,
      session = session,
    )

    val density = request.environment.density
    val pointerForwarding = activeRenderer?.browser?.let { browser ->
      Modifier.pointerInput(browser, density, taps, onTap, coordinated, moveScope, onPressSample) {
        val releases = DesktopReleaseCoordinator(browser::sendMouseEvent, onTap, coordinated, moveScope)
        val pointer = DesktopLivePointer(browser, density, focusRequester, taps, releases, onPressSample)
        awaitPointerEventScope { while (true) pointer.on(awaitPointerEvent()) }
      }
    } ?: Modifier
    Box(
      modifier
        .height(with(LocalDensity.current) { pageHeightPx.toDp() })
        .focusRequester(focusRequester)
        .onFocusChanged { state -> activeRenderer?.browser?.setFocus(state.isFocused) }
        .onKeyEvent { event -> forwardDesktopKeyEvent(activeRenderer, event, taps, heldKeys) }
        .focusable()
        .then(pointerForwarding),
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
internal fun LiveWebRequest.rememberDesktopSectionTaps(
  session: DesktopLiveSession,
  coordinated: Boolean,
): SectionTaps? {
  val applyWithSnapshots: suspend (LiveReveal?, suspend () -> Unit) -> Unit = { live, apply ->
    applyCoordinatedDesktop(live, session, apply)
  }
  return rememberSectionTaps(
    renderer = session.renderer,
    targeting = TapTargeting.UnderThePointer,
    onApply = applyWithSnapshots.takeIf { coordinated },
  ) { evaluateOnceInPageOrNull(it) }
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
    val isApplied: Boolean get() = applied.isCompleted

    fun markApplied() {
      applied.complete(Unit)
    }
  }

  private sealed interface TapPhase {
    data object Pending : TapPhase

    class AwaitingToggle(val opens: Boolean, val decidedAt: TimeMark) : TapPhase

    data object JustShown : TapPhase

    data object Shown : TapPhase
  }

  private class LastTap(var phase: TapPhase) {
    val answered = CompletableDeferred<Unit>()

    fun reportShowing(): TapShowing = when (phase) {
      TapPhase.Pending, is TapPhase.AwaitingToggle -> TapShowing.NotYet
      TapPhase.JustShown -> TapShowing.JustShown.also { phase = TapPhase.Shown }
      TapPhase.Shown -> TapShowing.Shown
    }
  }

  var renderer by mutableStateOf<DesktopWebRenderer?>(null)
  internal var onCoordinatedRepaint: (() -> Unit)? = null
  private var drawing by mutableStateOf(Drawing(frame = null, settled = true))
  private val lock = Any()
  private var lastTap = LastTap(TapPhase.Shown)
  private var staged: CoordinatedStage? = null

  val frame: ImageBitmap? get() = drawing.frame
  val settled: Boolean get() = drawing.settled
  val isStaging: Boolean get() = synchronized(lock) { staged != null }
  val awaitingFollowUp: Boolean
    get() = synchronized(lock) {
      val awaitingDomApply = staged?.let { !it.isApplied } == true
      !drawing.settled && !awaitingDomApply
    }

  fun appliedStage(): CoordinatedStage? = synchronized(lock) {
    staged?.takeIf { it.isApplied }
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
        lastTap.phase = TapPhase.JustShown
        lastTap.answered.complete(Unit)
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

  fun tapped(tap: SectionTap): Deferred<Unit> {
    val next = LastTap(TapPhase.Pending)
    synchronized(lock) {
      lastTap.answered.cancel()
      lastTap = next
      drawing = Drawing(drawing.frame, settled = false)
    }
    tap.whenDecided { decided(next, tap.section) }
    return next.answered
  }

  private fun decided(tap: LastTap, hit: SectionHit?) = synchronized(lock) {
    if (tap.phase != TapPhase.Pending) return@synchronized
    tap.phase = if (hit == null) {
      TapPhase.JustShown
    } else {
      TapPhase.AwaitingToggle(opens = !hit.open, decidedAt = clock.markNow())
    }
  }

  suspend fun lastTapShowing(evaluate: suspend (String) -> String?): TapShowing {
    val toggle = synchronized(lock) { lastTap.phase as? TapPhase.AwaitingToggle }
    val toggleShown = toggle != null && showsToggle(toggle, evaluate)
    return synchronized(lock) {
      if (toggleShown && lastTap.phase === toggle) lastTap.phase = TapPhase.JustShown
      lastTap.reportShowing()
    }
  }

  private suspend fun showsToggle(toggle: TapPhase.AwaitingToggle, evaluate: suspend (String) -> String?): Boolean =
    toggle.decidedAt.elapsedNow() >= LIVE_TOGGLE_PATIENCE ||
      evaluate(SectionTapScripts.showsTapped(toggle.opens)) == true.toString()

  fun drawn(
    shown: ImageBitmap?,
    page: PageFollow,
    lastTapShown: Boolean,
    forStage: CoordinatedStage? = null,
  ) {
    val painted = synchronized(lock) {
      val activeStage = staged
      if (activeStage != null) {
        if (activeStage === forStage && page == PageFollow.Still && shown != null) {
          activeStage.ready.complete(shown)
        }
        return@synchronized false
      }
      val tapShown = lastTapShown && lastTap.phase == TapPhase.Shown
      val settled = tapShown && page == PageFollow.Still
      val heightChanged = shown != null && shown.height != drawing.frame?.height
      drawing = Drawing(shown ?: drawing.frame, settled)
      if (settled || (tapShown && heightChanged)) lastTap.answered.complete(Unit)
      shown != null
    }
    if (painted) onFramePainted()
  }
}

@Composable
private fun DesktopLiveSessionEffect(
  pool: WebRendererPool<DesktopWebRenderer>,
  request: LiveWebRequest,
  initialHeightPx: Int,
  onStateChange: (LiveWebState) -> Unit,
  onLinkTap: (String) -> Unit,
  session: DesktopLiveSession,
  browserCalls: CoroutineDispatcher = Dispatchers.IO,
) {
  val latestStateChange by rememberUpdatedState(onStateChange)
  val latestLinkTap by rememberUpdatedState(onLinkTap)
  val scope = rememberCoroutineScope()

  LaunchedEffect(request) {
    val viewport = LiveViewportSize(request.environment, initialHeightPx, request.sectionToggles)
    val frames = Channel<ReceivedFrame>(Channel.CONFLATED)
    val repaintRequests = Channel<Unit>(Channel.CONFLATED)
    var followJob: Job? = null
    val steps = object : LivePageSteps<DesktopWebRenderer> {
      override suspend fun prepare(renderer: DesktopWebRenderer) {
        withContext(browserCalls) { viewport.applyTo(renderer) }
        renderer.setLiveFrameSink { raw -> frames.trySend(ReceivedFrame(raw, session.appliedStage())) }
      }

      override suspend fun loadAndAwait(renderer: DesktopWebRenderer): Boolean {
        val initial = withContext(browserCalls) {
          loadInitialDesktopFrame(renderer, request, viewport) { url -> scope.launch { latestLinkTap(url) } }
        }
        session.loaded(initial)
        return initial != null
      }

      override fun onReady(renderer: DesktopWebRenderer?) {
        session.renderer = renderer
        if (renderer != null) {
          session.onCoordinatedRepaint = { repaintRequests.trySend(Unit) }
          followJob = launch(browserCalls) {
            LiveFrameFollower(viewport, session, renderer).follow(frames, repaintRequests)
          }
        }
      }

      override suspend fun cleanUp(renderer: DesktopWebRenderer) {
        session.onCoordinatedRepaint = null
        followJob?.cancelAndJoin()
        renderer.setLiveFrameSink(null)
        frames.close()
        repaintRequests.close()
        withContext(browserCalls) { renderer.browser.setFocus(false) }
      }
    }
    runPooledLiveSession(pool, request.environment.theme.dark, steps) { latestStateChange(it) }
  }
}

interface LiveViewportSurface {
  suspend fun evaluate(script: String): String?
  fun configureViewport(viewport: DesktopViewport)
  fun invalidate()
}

internal enum class TapShowing {
  NotYet,
  JustShown,
  Shown,
}

internal enum class PageFollow {
  Still,
  Resized,
  Unread,
}

internal class ReceivedFrame(
  val raw: RawPaintFrame,
  val forStage: DesktopLiveSession.CoordinatedStage?,
)

internal class LiveFrameFollower(
  private val viewport: LiveViewportSize,
  private val session: DesktopLiveSession,
  private val surface: LiveViewportSurface,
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
        FollowEvent.Recheck -> if (session.awaitingFollowUp) repaintAtPageHeight()
      }
    }
  }

  private suspend fun show(received: ReceivedFrame) {
    val raw = received.raw
    val stage = received.forStage
    val tapShowing = session.lastTapShowing(surface::evaluate)
    if (tapShowing == TapShowing.JustShown) viewport.renewAttempts()
    val lastTapShown = tapShowing != TapShowing.NotYet
    if (viewport.matches(raw)) {
      val page = viewport.followPage(surface)
      val bitmap = if (session.isStaging) {
        if (page == PageFollow.Still) raw.toImageBitmap() else null
      } else {
        raw.takeIf { hold.shows(resized = page == PageFollow.Resized) }?.toImageBitmap()
      }
      session.drawn(shown = bitmap, page = page, lastTapShown = lastTapShown, forStage = stage)
    } else {
      session.drawn(shown = null, page = PageFollow.Resized, lastTapShown = lastTapShown, forStage = stage)
    }
  }

  private suspend fun repaintAtPageHeight() {
    if (viewport.followPage(surface) != PageFollow.Resized) surface.invalidate()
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
  private var remainingRereads = MAX_PAGE_REREADS
  private val logicalHeight get() = sizing.current
  private val heightPx get() = ceil(logicalHeight * density).toInt()
  private val viewport get() = DesktopViewport(logicalWidth, logicalHeight, density)

  fun matches(raw: RawPaintFrame): Boolean = raw.widthPx in widthPx..surfaceWidth && raw.heightPx == heightPx

  fun applyTo(surface: LiveViewportSurface) {
    surface.configureViewport(viewport)
  }

  fun renewAttempts() {
    sizing.renewResizes()
    remainingRereads = MAX_PAGE_REREADS
  }

  private fun followUnread(): PageFollow {
    if (remainingRereads == 0) return PageFollow.Still
    remainingRereads--
    return PageFollow.Unread
  }

  suspend fun followPage(surface: LiveViewportSurface): PageFollow {
    val extent = surface.evaluate(PageExtent.READ) ?: return followUnread()
    remainingRereads = MAX_PAGE_REREADS
    val pageHeight = PageExtent.wholeCssPx(extent)
    val resized = pageHeight != null && sizing.follow(pageHeight)
    if (resized) {
      applyTo(surface)
      surface.invalidate()
    }
    return if (resized) PageFollow.Resized else PageFollow.Still
  }

  suspend fun capturePaint(renderer: DesktopWebRenderer): ImageBitmap? = renderer.capturePaint(
    viewport,
    expectedPx = IntSize(widthPx, heightPx),
    timeout = LIVE_PAINT_TIMEOUT,
  )?.bitmap
}

private suspend fun loadInitialDesktopFrame(
  renderer: DesktopWebRenderer,
  request: LiveWebRequest,
  viewport: LiveViewportSize,
  onLinkTap: (String) -> Unit,
): ImageBitmap? {
  val loaded = renderer.loadAndAwaitFinished(
    page = request.page,
    javaScriptRequested = request.javaScriptRequested,
    timeout = LIVE_LOAD_TIMEOUT,
    onLinkTap = onLinkTap,
  )
  if (!loaded) return null
  viewport.followPage(renderer)
  return viewport.capturePaint(renderer)
}

private val SyntheticAwtComponent: Component = object : Component() {}

private class DesktopLivePointer(
  private val browser: CefBrowser,
  private val density: Float,
  private val focusRequester: FocusRequester,
  private val taps: SectionTaps?,
  private val releases: DesktopReleaseCoordinator,
  private val onPressSample: (Deferred<String?>) -> Unit,
) {
  private val wheel = WheelDeltaAccumulator()
  private var primaryDown = false

  fun on(event: PointerEvent) {
    val change = event.changes.firstOrNull()
    if (event.buttons.isSecondaryPressed || change == null) return
    val at = IntOffset(
      (change.position.x / density).roundToInt().coerceAtLeast(0),
      (change.position.y / density).roundToInt().coerceAtLeast(0),
    )
    when (event.type) {
      PointerEventType.Press -> press(change, at)
      PointerEventType.Release -> release(change, at)
      PointerEventType.Move -> {
        taps?.move(change.position)
        val held = if (event.buttons.isPrimaryPressed) InputEvent.BUTTON1_DOWN_MASK else 0
        browser.sendMouseEvent(mouseEvent(MouseEvent.MOUSE_MOVED, change.uptimeMillis, at, held))
      }
      PointerEventType.Scroll -> {
        taps?.cancel()
        scroll(change, at)
      }
      PointerEventType.Enter -> cross(MouseEvent.MOUSE_ENTERED, change, at)
      PointerEventType.Exit -> cross(MouseEvent.MOUSE_EXITED, change, at)
      else -> taps?.cancel()
    }
  }

  private fun press(change: PointerInputChange, at: IntOffset) {
    val uptime = change.uptimeMillis
    releases.flush()
    taps?.start(change.position, uptime)?.let(onPressSample)
    focusRequester.requestFocus()
    browser.setFocus(true)
    browser.sendMouseEvent(mouseEvent(MouseEvent.MOUSE_MOVED, uptime, at))
    change.consume()
    primaryDown = true
    browser.sendMouseEvent(mouseEvent(MouseEvent.MOUSE_PRESSED, uptime, at, InputEvent.BUTTON1_DOWN_MASK))
  }

  private fun release(change: PointerInputChange, at: IntOffset) {
    val uptime = change.uptimeMillis
    val tap = taps?.finish(change.position, uptime)
    val wasDown = primaryDown
    primaryDown = false
    if (wasDown) change.consume()
    when {
      tap != null -> releases.handle(tap, wasDown, at, uptime)
      wasDown -> browser.sendMouseEvent(mouseEvent(MouseEvent.MOUSE_RELEASED, uptime, at))
    }
  }

  private fun cross(id: Int, change: PointerInputChange, at: IntOffset) {
    taps?.cancel()
    browser.sendMouseEvent(mouseEvent(id, change.uptimeMillis, at))
  }

  private fun scroll(change: PointerInputChange, at: IntOffset) {
    val pixels = wheel.accumulatePixels(change.scrollDelta.y)
    if (pixels == 0) return
    val event = MouseWheelEvent(
      SyntheticAwtComponent,
      MouseEvent.MOUSE_WHEEL,
      change.uptimeMillis,
      0,
      at.x,
      at.y,
      0,
      false,
      MouseWheelEvent.WHEEL_UNIT_SCROLL,
      1,
      -pixels,
    )
    browser.sendMouseWheelEvent(event)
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
    val at: IntOffset,
    val uptime: Long,
    var settled: Boolean = false,
  )

  private var pending: PendingRelease? = null

  fun flush() {
    val held = pending ?: return
    if (held.tap.decided) {
      settleOnce(held, held.tap.section)
    } else {
      pending = null
    }
  }

  fun handle(tap: SectionTap, wasDown: Boolean, at: IntOffset, uptime: Long) {
    val release = PendingRelease(tap, wasDown, at, uptime)
    when {
      !coordinated -> releaseToPage(release)
      tap.decided -> settle(release, tap.section)
      else -> {
        pending = release
        scope.launch {
          settleOnce(release, tap.awaitDecided())
        }
      }
    }
  }

  private fun settleOnce(release: PendingRelease, hit: SectionHit?) {
    if (release.settled) return
    release.settled = true
    if (pending === release) pending = null
    settle(release, hit)
  }

  private fun settle(release: PendingRelease, hit: SectionHit?) {
    if (hit != null) cancelPressedAndCoordinate(release) else releaseToPage(release)
  }

  private fun releaseToPage(release: PendingRelease) {
    if (release.wasDown) sendDuring(release, MouseEvent.MOUSE_RELEASED, release.at)
    release.tap.commitNative()
    onTap(release.tap)
  }

  private fun cancelPressedAndCoordinate(release: PendingRelease) {
    cancelNativePress(release)
    coordinate(release)
  }

  private fun cancelNativePress(release: PendingRelease) {
    if (release.wasDown) {
      sendDuring(release, MouseEvent.MOUSE_EXITED, release.at)
      sendDuring(release, MouseEvent.MOUSE_RELEASED, IntOffset(-1, -1))
    }
  }

  private fun sendDuring(release: PendingRelease, id: Int, at: IntOffset) =
    sendMouseEvent(mouseEvent(id, release.uptime, at))

  private fun coordinate(release: PendingRelease) {
    onTap(release.tap)
    release.tap.commitCoordinated()
  }
}

private fun mouseEvent(id: Int, uptime: Long, at: IntOffset, modifiers: Int = 0): MouseEvent {
  val pressesOrReleases = id == MouseEvent.MOUSE_PRESSED || id == MouseEvent.MOUSE_RELEASED
  val clicks = if (pressesOrReleases) 1 else 0
  val button = if (pressesOrReleases) MouseEvent.BUTTON1 else MouseEvent.NOBUTTON
  return MouseEvent(SyntheticAwtComponent, id, uptime, modifiers, at.x, at.y, clicks, false, button)
}
