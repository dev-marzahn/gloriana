package dev.marzahn.gloriana.ui.rendering.web.live

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fleeksoft.ksoup.Ksoup
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.LiveWebViewEnvironment
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.rendering.web.awaitVisualState
import dev.marzahn.gloriana.ui.rendering.web.document.CssEasing
import dev.marzahn.gloriana.ui.rendering.web.snapshots.AndroidSnapshotBudget
import dev.marzahn.gloriana.ui.rendering.web.snapshots.AndroidSnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.rendering.web.snapshots.PageReader
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.Tier2SnapshotMessage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.WebTierDisplay
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val LIVE_TAG = "web-message"
private const val LIVE_PAGE_TAG = "page"
private const val SNAP_TAG = "snap-message"

class AndroidCoordinatedRevealDeviceTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var env: LiveWebViewEnvironment
  private lateinit var driver: LiveWebMessageDriver

  @Before
  fun setUp() = runBlocking {
    env = LiveWebViewEnvironment.create()
    driver = LiveWebMessageDriver(compose, env)
  }

  @After
  fun tearDown() = runBlocking { env.close() }

  @Test
  fun coordinatedReducedMotionLiveCloseHoldsDomAndHeightUntilSharedSnapshotIsReady() {
    val snapLines = (1..8).joinToString("<br>") { "Older line $it." }
    val liveLines = (1..8).joinToString("<br>") { "Status line $it." }
    val snapRendered = renderSection("<details class=\"s\" open><summary>Status</summary>$snapLines</details>")
    val liveDetails = "<details class=\"s\" open><summary>Status</summary>$liveLines</details>"
    val liveRendered = renderSection(liveDetails.repeat(2))
    val closedSnapRequested = CompletableDeferred<Unit>()
    val releaseClosedSnap = CompletableDeferred<Unit>()
    val initialRenders = MutableStateFlow(0)
    val gatedRenderer = gatedSnapshotRenderer(
      AndroidSnapshotRenderer(env.pool), closedSnapRequested, releaseClosedSnap, initialRenders,
    )
    val liveHeight = MutableStateFlow(0)
    val snapHeight = MutableStateFlow(0)
    val pairedHeights = mutableListOf<Pair<Int, Int>>()
    var recording = false
    val coordinator = LiveWebCoordinator()

    compose.setContent {
      CoordinatedAndroidPair(
        env, snapRendered, liveRendered, gatedRenderer, coordinator,
        onSnapHeight = { snapHeight.value = it },
        onLiveHeight = { liveHeight.value = it },
        onFrameDraw = { if (recording) pairedHeights += liveHeight.value to snapHeight.value },
      )
    }

    compose.waitUntil(WAIT_MS) {
      initialRenders.value >= 2 &&
        compose.onAllNodes(hasClickAction() and hasTestTag(LIVE_PAGE_TAG)).fetchSemanticsNodes().size == 1 &&
        liveHeight.value > 0 &&
        snapHeight.value > 0
    }
    compose.waitForIdle()

    compose.onNode(hasClickAction() and hasTestTag(LIVE_PAGE_TAG)).performSemanticsAction(SemanticsActions.OnClick)
    driver.awaitView { it?.shown == true }
    runBlocking { driver.livePage.awaitVisualState() }
    compose.waitForIdle()
    val openLiveHeight = liveHeight.value
    val openSnapHeight = snapHeight.value

    recording = true
    try {
      driver.tapLiveSummary()
      compose.waitUntil(WAIT_MS) { closedSnapRequested.isCompleted }
      compose.waitForIdle()

      driver.assertEverySectionOpen()
      assertTrue(liveHeight.value >= openLiveHeight - HEIGHT_TOLERANCE_PX, "Live height shrank early")
    } finally {
      releaseClosedSnap.complete(Unit)
    }
    compose.waitUntil(WAIT_MS) { liveHeight.value < openLiveHeight / 2 && snapHeight.value < openSnapHeight / 2 }
    assertFalse(driver.anySectionOpen(), "Both duplicate sections must be closed after coordinated reveal")
    assertTrue(
      pairedHeights.any { (live, snap) -> live < openLiveHeight && snap < openSnapHeight },
      "No draw observed both rows shrunk: $pairedHeights",
    )
    assertTrue(
      pairedHeights.none { (live, snap) -> (live < openLiveHeight) != (snap < openSnapHeight) },
      "Rows changed on different draws (openLive=$openLiveHeight, openSnap=$openSnapHeight): $pairedHeights",
    )
    coordinator.clear()
  }

  @Test
  fun coordinatedTapHoldsReleasePastTapTimeoutWithBoundedFallback() {
    assertUndecidedTapSchedulesBoundedFallbackBeyondTapTimeout(coordinated = true)
  }

  @Test
  fun directTapHoldsReleasePastTapTimeoutWithBoundedFallback() {
    assertUndecidedTapSchedulesBoundedFallbackBeyondTapTimeout(coordinated = false)
  }

  @Test
  fun coordinatedSectionTapCancelsNativeReleaseAndCommitsCoordinated() {
    withSectionDriver(coordinated = true) { surface, sectionDriver, up ->
      val hit = CompletableDeferred<String?>()
      var committedNative: Boolean? = null
      val tap = SectionTap(hit, density = 1f) { _, nativeToggled, _ ->
        committedNative = nativeToggled
      }
      compose.runOnUiThread {
        sectionDriver.released(tap, up)
        hit.complete("1|100|Status")
        surface.host.flushPosted()
      }
      assertTrue(surface.host.delayed.isEmpty(), "Decided tap must clear fallback callback")
      assertEquals(listOf(MotionEvent.ACTION_CANCEL), surface.deliveredActions)
      assertEquals(false, committedNative, "Coordinated section tap must commit coordinated, not native")
    }
  }

  @Test
  fun directCloseStartsClosingCurveWhenPressDecisionArrivesAfterTapTimeout() {
    val curveDurationMs = 300L
    val openHeightPx = 5_400
    val maxHeightPx = 16_000
    val easing = CssEasing(durationMs = curveDurationMs, stops = listOf(0f, 0.5f, 1f))
    val toggles = SectionToggles(window = curveDurationMs.milliseconds, easing = easing)
    val sizing = LivePageHeight(initial = openHeightPx, limit = maxHeightPx, toggles = toggles)
    withSectionDriver(coordinated = false, sizing = sizing, toggles = toggles) { surface, sectionDriver, up ->
      val hit = CompletableDeferred<String?>()
      var committedNative: Boolean? = null
      val tap = SectionTap(hit, density = 1f) { _, nativeToggled, _ ->
        committedNative = nativeToggled
      }
      compose.runOnUiThread {
        sectionDriver.released(tap, up)
        surface.host.runDelayedUpTo(ViewConfiguration.getTapTimeout().toLong())
        hit.complete("1|132|Status")
        surface.host.flushPosted()
      }
      assertTrue(surface.host.delayed.isEmpty(), "Decided tap must clear fallback callback")
      assertTrue(sectionDriver.shownPx != null, "Direct close must start closing curve after tap timeout")
      assertTrue(surface.deliveredActions.isEmpty(), "Curved close must defer native toggle behind animation frames")
      compose.runOnUiThread {
        surface.host.flushAnimationFrames()
        surface.host.flushAnimationFrames()
      }
      assertEquals(listOf(MotionEvent.ACTION_UP), surface.deliveredActions)
      assertEquals(true, committedNative, "Curved direct close must deliver native toggle after two animation frames")
    }
  }

  private fun assertUndecidedTapSchedulesBoundedFallbackBeyondTapTimeout(coordinated: Boolean) {
    withSectionDriver(coordinated = coordinated) { surface, sectionDriver, up ->
      var committedNative: Boolean? = null
      val tap = SectionTap(CompletableDeferred(), density = 1f) { _, nativeToggled, _ ->
        committedNative = nativeToggled
      }
      compose.runOnUiThread {
        sectionDriver.released(tap, up)
        assertTrue(
          surface.deliveredActions.isEmpty(),
          "Native event delivered while undecided: ${surface.deliveredActions}",
        )
        val fallback = surface.host.delayed.single()
        assertTrue(
          fallback.delayMillis > ViewConfiguration.getTapTimeout().toLong(),
          "Fallback delay ${fallback.delayMillis}ms must outlast tap timeout ${ViewConfiguration.getTapTimeout()}ms",
        )
        fallback.action.run()
      }
      assertEquals(listOf(MotionEvent.ACTION_UP), surface.deliveredActions)
      assertEquals(true, committedNative, "Timed-out tap must commit native release")
    }
  }

  private fun withSectionDriver(
    coordinated: Boolean,
    sizing: LivePageHeight? = null,
    toggles: SectionToggles? = null,
    block: (RecordingPageSurface, LiveSectionDriver, MotionEvent) -> Unit,
  ) {
    compose.setContent {}
    compose.waitForIdle()
    val surface = RecordingPageSurface(RecordingHostView(compose.activity), sizing = sizing, toggles = toggles)
    val sectionDriver = LiveSectionDriver(surface)
    val scope = CoroutineScope(Dispatchers.Main.immediate)
    sectionDriver.reveal = if (coordinated) SectionReveal(scope = scope) else SectionReveal.Immediate
    val up = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_UP, 0f, 0f, 0)
    try {
      block(surface, sectionDriver, up)
    } finally {
      up.recycle()
      compose.runOnUiThread { sectionDriver.detach() }
      scope.cancel()
    }
  }
}

private fun LiveWebMessageDriver.assertEverySectionOpen() {
  val openStates = sectionOpenStates()
  assertTrue(
    openStates.isNotEmpty() && openStates.all { it },
    "Live DOM closed before shared snapshot was ready (openStates=$openStates)",
  )
}

private fun LiveWebMessageDriver.sectionOpenStates(): List<Boolean> = runBlocking(Dispatchers.Main) {
  livePage.awaitVisualState()
  val raw = PageReader(livePage).read(
    "[...document.querySelectorAll('details')].map(d => d.open ? '1' : '0').join(',')",
  )
  raw?.split(',')?.filter { it.isNotEmpty() }?.map { it == "1" }.orEmpty()
}

private fun LiveWebMessageDriver.anySectionOpen(): Boolean = runBlocking(Dispatchers.Main) {
  livePage.awaitVisualState()
  PageReader(livePage).read("String([...document.querySelectorAll('details')].some(d => d.open))") == "true"
}

private fun renderSection(details: String): RenderedMessage.Rendered =
  assertIs(MessagePipeline.renderStandalone("<style>.s{color:inherit;}</style>$details"))

private fun gatedSnapshotRenderer(
  delegate: SnapshotRenderer,
  closedRequested: CompletableDeferred<Unit>,
  releaseClosed: CompletableDeferred<Unit>,
  initialRenders: MutableStateFlow<Int>,
): SnapshotRenderer = object : SnapshotRenderer {
  override suspend fun render(request: SnapshotRequest): SnapshotResult {
    val hasOpen = Ksoup.parse(request.page.html).select("details[open]").isNotEmpty()
    if (!hasOpen) {
      closedRequested.complete(Unit)
      withTimeout(WAIT_MS) { releaseClosed.await() }
    }
    return delegate.render(request).also { if (hasOpen) initialRenders.value += 1 }
  }
}

@Composable
private fun CoordinatedAndroidPair(
  env: LiveWebViewEnvironment,
  snapRendered: RenderedMessage.Rendered,
  liveRendered: RenderedMessage.Rendered,
  renderer: SnapshotRenderer,
  coordinator: LiveWebCoordinator,
  onSnapHeight: (Int) -> Unit,
  onLiveHeight: (Int) -> Unit,
  onFrameDraw: () -> Unit,
) {
  val scope = rememberCoroutineScope()
  val reveal = remember(scope) { SectionReveal(scope = scope, timeout = 10.seconds) }
  var open by remember { mutableStateOf(true) }
  var stagedOpen by remember { mutableStateOf(true) }
  var generation by remember { mutableStateOf<SectionReveal.Generation?>(null) }
  if (open != stagedOpen) {
    SideEffect {
      stagedOpen = open
      generation = reveal.begin()
    }
  }
  val anchor = remember(reveal) { sectionMoveAnchor(reveal) }
  val states = BlockStates(mapOf(BlockKind.Html("Status") to stagedOpen)) { _, next -> open = next }
  val cache = remember { SnapshotCache(AndroidSnapshotBudget(env.context)) }
  val host = remember { AndroidLiveWebViewHost(env.pool) }
  GlorianaTheme(WidthClass.of(400.dp), reducedMotion = true) {
    CompositionLocalProvider(LocalSectionMoveAnchor provides anchor) {
      Column(
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .drawWithContent {
            drawContent()
            onFrameDraw()
          },
      ) {
        Tier2SnapshotMessage(
          rendered = snapRendered,
          style = TextStyle(fontSize = 16.sp),
          color = Color.Black,
          loadImages = false,
          modifier = Modifier.testTag(SNAP_TAG).onSizeChanged { onSnapHeight(it.height) },
          display = WebTierDisplay(javaScript = JavaScriptPolicy(), blockStates = states),
          renderer = renderer,
          cache = cache,
          liveCoordinator = coordinator,
          liveHost = host,
        )
        Tier2SnapshotMessage(
          rendered = liveRendered,
          style = TextStyle(fontSize = 16.sp),
          color = Color.Black,
          loadImages = false,
          modifier = Modifier.testTag(LIVE_TAG),
          contentModifier = Modifier.testTag(LIVE_PAGE_TAG).onSizeChanged { onLiveHeight(it.height) },
          display = WebTierDisplay(javaScript = JavaScriptPolicy(), blockStates = states),
          renderer = renderer,
          cache = cache,
          liveCoordinator = coordinator,
          liveHost = host,
        )
      }
    }
  }
  generation?.let { active ->
    SideEffect { reveal.seal(active) }
  }
}

private class RecordingPageSurface(
  override val host: RecordingHostView,
  override val sizing: LivePageHeight? = null,
  override val toggles: SectionToggles? = null,
) : LivePageSurface {
  val deliveredActions = mutableListOf<Int>()
  override val page: WebView? = null
  override val pageExtentPx: Int? = null

  override fun resizeBeforeTheListFollows(heightPx: Int) = Unit

  override fun deliverRelease(event: MotionEvent) {
    deliveredActions += event.actionMasked
  }

  override fun freezePicture() = Unit

  override fun unfreezePicture() = Unit
}

private data class DelayedAction(val action: Runnable, val delayMillis: Long)

private class RecordingHostView(context: Context) : View(context) {
  val posted = mutableListOf<Runnable>()
  val delayed = mutableListOf<DelayedAction>()
  val animationFrames = mutableListOf<Runnable>()

  override fun post(action: Runnable): Boolean {
    posted += action
    return true
  }

  override fun postDelayed(action: Runnable, delayMillis: Long): Boolean {
    delayed += DelayedAction(action, delayMillis)
    return true
  }

  override fun postOnAnimation(action: Runnable) {
    animationFrames += action
  }

  override fun removeCallbacks(action: Runnable?): Boolean =
    delayed.removeAll { it.action === action }

  fun flushPosted() {
    val pending = posted.toList()
    posted.clear()
    pending.forEach(Runnable::run)
  }

  fun runDelayedUpTo(elapsedMillis: Long) {
    val due = delayed.filter { it.delayMillis <= elapsedMillis }
    delayed.removeAll(due)
    due.forEach { it.action.run() }
  }

  fun flushAnimationFrames() {
    val pending = animationFrames.toList()
    animationFrames.clear()
    pending.forEach(Runnable::run)
  }
}

private fun sectionMoveAnchor(reveal: SectionReveal): SectionMoveAnchor =
  object : SectionMoveAnchor {
    override val reveal: SectionReveal = reveal
    override fun moving(fromPx: Int): SectionMove = SectionMove(fromPx)
  }
