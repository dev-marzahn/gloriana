package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.logic.images.ImageRefusalReason
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.testing.HeavyE2e
import dev.marzahn.gloriana.logic.testing.JCEF_LIVE_TAG
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.links.MessageLinkHost
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.BlockedJavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.BoundedWebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefConfig
import dev.marzahn.gloriana.ui.rendering.web.DesktopSnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.DesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.createDesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCacheBudget
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotConstants
import dev.marzahn.gloriana.ui.rendering.web.snapshots.TestTier2SnapshotMessage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.WebTierDisplay
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.TestInstance
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val COORDINATED_WAIT_TIMEOUT_MS = 15_000L

@OptIn(ExperimentalTestApi::class)
@HeavyE2e
@Tag(JCEF_LIVE_TAG)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DesktopCoordinatedRevealJcefTest {
  private val refusingFetcher: suspend (String, AllowedWebImages) -> ImageFetchResult = { _, _ ->
    ImageFetchResult.Refused(ImageRefusalReason.NotAllowed)
  }
  private val inUseCount = MutableStateFlow(0)
  private val pool: WebRendererPool<DesktopWebRenderer> = run {
    val delegate = BoundedWebRendererPool(DesktopJcefConfig.DESKTOP_POOL_CAPACITY) {
      withContext(Dispatchers.IO) {
        createDesktopWebRenderer(fetchImage = refusingFetcher, gate = BlockedJavaScriptGate)
      }
    }
    object : WebRendererPool<DesktopWebRenderer> by delegate {
      override suspend fun acquire(dark: Boolean): DesktopWebRenderer =
        delegate.acquire(dark).also { inUseCount.update { count -> count + 1 } }

      override suspend fun release(renderer: DesktopWebRenderer) {
        try {
          delegate.release(renderer)
        } finally {
          inUseCount.update { it - 1 }
        }
      }
    }
  }

  @AfterAll
  fun tearDown() = runBlocking { pool.close() }

  @Test
  fun `under reduced motion desktop live close holds snapshot release until the resized JCEF frame commits`() =
    runComposeUiTest {
      val liveLines = (1..12).joinToString("<br>") { "Status line $it" }
      val snapLines = (1..4).joinToString("<br>") { "Older line $it" }
      val liveMarkup = "<style>.s{color:inherit;}</style>" +
        "<details class=\"s\" open><summary>Status</summary><div>$liveLines</div></details>"
      val snapMarkup = "<style>.s{color:inherit;}</style>" +
        "<details class=\"s\" open><summary>Status</summary><div>$snapLines</div></details>"
      val liveRendered: RenderedMessage.Rendered = assertIs(MessagePipeline.renderStandalone(liveMarkup))
      val snapRendered: RenderedMessage.Rendered = assertIs(MessagePipeline.renderStandalone(snapMarkup))
      val cache = SnapshotCache(SnapshotCacheBudget { SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES })
      val coordinator = LiveWebCoordinator()
      val liveState = MutableStateFlow<LiveWebState?>(null)
      val liveHeight = MutableStateFlow(0)
      val snapHeight = MutableStateFlow(0)
      val pairedHeights = mutableListOf<Pair<Int, Int>>()
      var recording = false
      setContent {
        CoordinatedLiveAndSnapshot(
          snapRendered = snapRendered,
          liveRendered = liveRendered,
          cache = cache,
          coordinator = coordinator,
          liveHost = trackingHost { liveState.value = it },
          onSnapHeight = { snapHeight.value = it },
          onLiveHeight = { liveHeight.value = it },
          onFrameDraw = { if (recording) pairedHeights += liveHeight.value to snapHeight.value },
        )
      }
      try {
        waitUntil(timeoutMillis = COORDINATED_WAIT_TIMEOUT_MS) { liveHeight.value > 150 }
        val openLiveHeight = liveHeight.value
        waitUntil(timeoutMillis = COORDINATED_WAIT_TIMEOUT_MS) { snapHeight.value > 90 }
        val openSnapHeight = snapHeight.value
        onNodeWithTag("live-page").performSemanticsAction(SemanticsActions.OnClick)
        waitUntil(timeoutMillis = COORDINATED_WAIT_TIMEOUT_MS) { liveState.value is LiveWebState.Active }
        recording = true
        onNodeWithTag("live-shared").performTouchInput { click(Offset(40f, 12f)) }
        waitUntil(timeoutMillis = COORDINATED_WAIT_TIMEOUT_MS) {
          liveHeight.value < openLiveHeight / 2 && snapHeight.value < openSnapHeight * 3 / 4
        }
        recording = false
        assertTrue(
          pairedHeights.none { (live, snap) -> snap < openSnapHeight && live >= openLiveHeight },
          "Snapshot shrank before live JCEF frame committed: $pairedHeights",
        )
      } finally {
        coordinator.clear()
        waitUntil(timeoutMillis = COORDINATED_WAIT_TIMEOUT_MS) { inUseCount.value == 0 }
      }
    }

  private fun trackingHost(onState: (LiveWebState) -> Unit): LiveWebViewHost {
    val delegate = DesktopLiveWebViewHost(pool)
    return object : LiveWebViewHost {
      override val isSupported: Boolean = delegate.isSupported

      @Composable
      override fun Content(
        request: LiveWebRequest,
        initialHeightPx: Int,
        onStateChange: (LiveWebState) -> Unit,
        onLinkTap: (String) -> Unit,
        modifier: Modifier,
      ) {
        delegate.Content(
          request = request,
          initialHeightPx = initialHeightPx,
          onStateChange = { state ->
            onState(state)
            onStateChange(state)
          },
          onLinkTap = onLinkTap,
          modifier = modifier,
        )
      }
    }
  }

  @Composable
  private fun CoordinatedLiveAndSnapshot(
    snapRendered: RenderedMessage.Rendered,
    liveRendered: RenderedMessage.Rendered,
    cache: SnapshotCache,
    coordinator: LiveWebCoordinator,
    liveHost: LiveWebViewHost,
    onSnapHeight: (Int) -> Unit,
    onLiveHeight: (Int) -> Unit,
    onFrameDraw: () -> Unit,
  ) {
    val snapshotRenderer = remember { DesktopSnapshotRenderer(pool) }
    val realTimeScope = rememberCoroutineScope { Dispatchers.Default }
    var open by remember { mutableStateOf(true) }
    val currentReveal = remember(realTimeScope) { SectionReveal(scope = realTimeScope, timeout = 10.seconds) }
    val pendingGen = remember { arrayOfNulls<SectionReveal.Generation>(1) }
    val anchor = remember(currentReveal) {
      object : SectionMoveAnchor {
        override val reveal: SectionReveal = currentReveal
        override fun moving(fromPx: Int): SectionMove = SectionMove(fromPx)
      }
    }
    val states = BlockStates(mapOf(BlockKind.Html("Status") to open)) { _, next ->
      if (open != next) {
        pendingGen[0] = currentReveal.begin()
        open = next
      }
    }
    GlorianaTheme(WidthClass.Expanded, reducedMotion = true) {
      MessageLinkHost {
        CompositionLocalProvider(LocalSectionMoveAnchor provides anchor) {
          Column(Modifier.size(360.dp, 600.dp).drawWithContent { drawContent(); onFrameDraw() }) {
            TestTier2SnapshotMessage(
              rendered = snapRendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              modifier = Modifier.testTag("snap-shared").onSizeChanged { onSnapHeight(it.height) },
              display = WebTierDisplay(blockStates = states),
              renderer = snapshotRenderer,
              cache = cache,
              liveCoordinator = coordinator,
              liveHost = liveHost,
            )
            TestTier2SnapshotMessage(
              rendered = liveRendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              modifier = Modifier.testTag("live-shared"),
              contentModifier = Modifier.testTag("live-page").onSizeChanged { onLiveHeight(it.height) },
              display = WebTierDisplay(blockStates = states),
              renderer = snapshotRenderer,
              cache = cache,
              liveCoordinator = coordinator,
              liveHost = liveHost,
            )
          }
        }
      }
    }
    val toSeal = pendingGen[0]
    if (toSeal != null) {
      SideEffect {
        pendingGen[0] = null
        currentReveal.seal(toSeal)
      }
    }
  }
}
