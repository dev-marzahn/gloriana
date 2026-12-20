package dev.marzahn.gloriana.ui.rendering.web.live

import android.content.Context
import android.view.MotionEvent
import android.view.View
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

      assertEverySectionOpen()
      assertTrue(liveHeight.value >= openLiveHeight - HEIGHT_TOLERANCE_PX, "Live height shrank early")
    } finally {
      releaseClosedSnap.complete(Unit)
    }
    compose.waitUntil(WAIT_MS) { liveHeight.value < openLiveHeight / 2 && snapHeight.value < openSnapHeight / 2 }
    assertFalse(anySectionOpen(), "Both duplicate sections must be closed after coordinated reveal")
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
  fun coordinatedTapDoesNotScheduleTapTimeoutFallback() {
    withSectionDriver(coordinated = true) { surface, sectionDriver, up ->
      val tap = SectionTap(CompletableDeferred(), density = 1f) { _, _, _ -> }
      compose.runOnUiThread {
        sectionDriver.released(tap, up)
        assertTrue(surface.host.delayed.isEmpty(), "Coordinated tap must not schedule tap-timeout fallback")
        assertTrue(
          surface.deliveredActions.isEmpty(),
          "Native event delivered while undecided: ${surface.deliveredActions}",
        )
      }
    }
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
      assertEquals(listOf(MotionEvent.ACTION_CANCEL), surface.deliveredActions)
      assertFalse(committedNative!!, "Coordinated section tap must commit coordinated, not native")
    }
  }

  @Test
  fun directTapSchedulesTapTimeoutFallbackWhileUndecided() {
    withSectionDriver(coordinated = false) { surface, sectionDriver, up ->
      val tap = SectionTap(CompletableDeferred(), density = 1f) { _, _, _ -> }
      compose.runOnUiThread {
        sectionDriver.released(tap, up)
        assertEquals(1, surface.host.delayed.size, "Direct tap must keep tap-timeout fallback")
      }
    }
  }

  private fun withSectionDriver(
    coordinated: Boolean,
    block: (RecordingPageSurface, LiveSectionDriver, MotionEvent) -> Unit,
  ) {
    compose.setContent {}
    compose.waitForIdle()
    val surface = RecordingPageSurface(RecordingHostView(compose.activity))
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

  private fun assertEverySectionOpen() {
    val openStates = sectionOpenStates()
    assertTrue(
      openStates.isNotEmpty() && openStates.all { it },
      "Live DOM closed before shared snapshot was ready (openStates=$openStates)",
    )
  }

  private fun sectionOpenStates(): List<Boolean> = runBlocking(Dispatchers.Main) {
    driver.livePage.awaitVisualState()
    val raw = PageReader(driver.livePage).read(
      "[...document.querySelectorAll('details')].map(d => d.open ? '1' : '0').join(',')",
    )
    raw?.split(',')?.filter { it.isNotEmpty() }?.map { it == "1" }.orEmpty()
  }

  private fun anySectionOpen(): Boolean = runBlocking(Dispatchers.Main) {
    driver.livePage.awaitVisualState()
    PageReader(driver.livePage).read("String([...document.querySelectorAll('details')].some(d => d.open))") == "true"
  }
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
) : LivePageSurface {
  val deliveredActions = mutableListOf<Int>()
  override val page: WebView? = null
  override val sizing: LivePageHeight? = null
  override val toggles: SectionToggles? = null
  override val pageExtentPx: Int? = null

  override fun resizeBeforeTheListFollows(heightPx: Int) = Unit

  override fun deliverRelease(event: MotionEvent) {
    deliveredActions += event.actionMasked
  }

  override fun freezePicture() = Unit

  override fun unfreezePicture() = Unit
}

private class RecordingHostView(context: Context) : View(context) {
  val posted = mutableListOf<Runnable>()
  val delayed = mutableListOf<Runnable>()

  override fun post(action: Runnable): Boolean {
    posted += action
    return true
  }

  override fun postDelayed(action: Runnable, delayMillis: Long): Boolean {
    delayed += action
    return true
  }

  fun flushPosted() {
    val pending = posted.toList()
    posted.clear()
    pending.forEach(Runnable::run)
  }
}

private fun sectionMoveAnchor(reveal: SectionReveal): SectionMoveAnchor =
  object : SectionMoveAnchor {
    override val reveal: SectionReveal = reveal
    override fun moving(fromPx: Int): SectionMove = SectionMove(fromPx)
  }
