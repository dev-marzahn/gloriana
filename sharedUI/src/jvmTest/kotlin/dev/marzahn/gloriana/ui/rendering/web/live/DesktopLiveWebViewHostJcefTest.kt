package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.logic.images.ImageRefusalReason
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.testing.HeavyE2e
import dev.marzahn.gloriana.logic.testing.JCEF_LIVE_TAG
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.links.MessageLinkHost
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.BlockedJavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.BoundedWebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefConfig
import dev.marzahn.gloriana.ui.rendering.web.DesktopSnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.DesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGateDecision
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGateStatus
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.createDesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.evaluateIdempotentString
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCacheBudget
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotConstants
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.TestTier2SnapshotMessage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.WebTierDisplay
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.link_prompt_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.getString
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.TestInstance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

private const val WAIT_TIMEOUT_MS = 15_000L
private const val SUMMARY_TOP_PROBE = "String(document.querySelector('summary').getBoundingClientRect().top)"
private const val SCROLLER_TOP_PROBE = "String(document.getElementById('scroller')?.scrollTop ?? 0)"
private fun sampledAgainstClosedProbe(twins: Boolean) = """
  (() => {
    const still = document.createElement('style');
    still.textContent = '*,*::before,*::after{transition:none!important} ::details-content{transition:none!important}';
    document.head.appendChild(still);
    const d = document.querySelector('details');
    if ($twins) d.after(d.cloneNode(true));
    const rows = [...document.querySelectorAll('details')];
    rows.forEach(row => row.open = true);
    const sample = ${SectionTapScripts.press("document.querySelector('details>summary')")};
    rows.forEach(row => row.open = false);
    const closedPage = ${PageExtent.CSS_PX};
    rows.slice(1).forEach(row => row.remove());
    still.remove();
    d.removeAttribute('${SectionTapScripts.TAPPED}');
    return sample.split('|')[1] + '|' + closedPage;
  })()
"""
private val SHOWS_TAPPED_WITH_AND_WITHOUT_MARKER_PROBE = """
  (() => {
    const d = document.querySelector('details');
    document.querySelectorAll('details').forEach(x => x.removeAttribute('${SectionTapScripts.TAPPED}'));
    const unmarked = ${SectionTapScripts.showsTapped(open = false)};
    d.setAttribute('${SectionTapScripts.TAPPED}', '');
    const marked = ${SectionTapScripts.showsTapped(open = false)};
    d.removeAttribute('${SectionTapScripts.TAPPED}');
    return unmarked + '|' + marked;
  })()
"""
private val EXTENT_BELOW_THE_VIEWPORT_PROBE = """
  (() => {
    const d = document.querySelector('details');
    const end = document.createElement('div');
    end.style.height = '10px';
    d.after(end);
    d.style.display = 'none';
    const extent = ${PageExtent.CSS_PX};
    const body = document.body.getBoundingClientRect().bottom + window.scrollY;
    const bottom = body + parseFloat(getComputedStyle(document.body).marginBottom);
    const viewport = window.innerHeight;
    d.style.display = '';
    end.remove();
    return [extent, bottom, viewport].join('|');
  })()
"""

@OptIn(ExperimentalTestApi::class)
@HeavyE2e
@Tag(JCEF_LIVE_TAG)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DesktopLiveWebViewHostJcefTest {
  private val allowJsGate = object : JavaScriptGate {
    override suspend fun evaluate(): JavaScriptGateDecision =
      JavaScriptGateDecision(JavaScriptGateStatus.Allowed)
  }
  private val inUseCount = MutableStateFlow(0)
  private var lastAcquiredRenderer: DesktopWebRenderer? = null
  private val jsAllowedPool = trackingDesktopJcefPool(allowJsGate, inUseCount) { lastAcquiredRenderer = it }
  private val blockedGatePool = trackingDesktopJcefPool(BlockedJavaScriptGate, inUseCount) { lastAcquiredRenderer = it }

  private fun trackingLiveHost(
    pool: WebRendererPool<DesktopWebRenderer>,
    onPressSample: (Deferred<String?>) -> Unit = {},
    onFramePainted: () -> Unit = {},
    onState: (LiveWebState) -> Unit,
  ): LiveWebViewHost = trackingDesktopLiveHost(pool, onPressSample, onFramePainted, onState)

  @AfterAll
  fun tearDown() = runBlocking {
    jsAllowedPool.close()
    blockedGatePool.close()
  }

  @Test
  fun `message goes live on desktop on tap and runs scripted fixture when level and gate allow it`() =
    runComposeUiTest {
      val scriptMarkup = RenderingFixtures.byName("javascript")
        .card["data"]!!.jsonObject["first_mes"]!!.jsonPrimitive.content
      val rendered: RenderedMessage.Rendered = assertIs(MessagePipeline.renderStandalone(scriptMarkup))
      val snapshotRenderer = DesktopSnapshotRenderer(jsAllowedPool)
      val cache = SnapshotCache(SnapshotCacheBudget { SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES })
      val coordinator = LiveWebCoordinator()
      var liveState: LiveWebState? = null
      val liveHost = trackingLiveHost(jsAllowedPool) { liveState = it }

      setContent {
        GlorianaTheme(WidthClass.Expanded) {
          MessageLinkHost {
            Box(Modifier.size(360.dp, 320.dp)) {
              TestTier2SnapshotMessage(
                rendered = rendered,
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
                modifier = Modifier.testTag("desktop-live-scripted"),
                display = WebTierDisplay(
                  javaScript = JavaScriptPolicy(level = JavaScriptLevel.Everywhere, gateAllowed = true),
                  blockStates = rememberLocalBlockStates(),
                ),
                renderer = snapshotRenderer,
                cache = cache,
                liveCoordinator = coordinator,
                liveHost = liveHost,
              )
            }
          }
        }
      }

      try {
        waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { runBlocking { cache.entryCount() } == 1 }

        onNodeWithTag("desktop-live-scripted").performClick()
        waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { liveState is LiveWebState.Active }
        assertEquals(LiveWebState.Active(javaScriptRunning = true), liveState)
        val active = requireNotNull(lastAcquiredRenderer)
        assertEquals(
          "1",
          runBlocking { active.evaluateIdempotentString("document.getElementById('bell-count')?.textContent") },
        )
      } finally {
        coordinator.clear()
        awaitSignal { inUseCount.first { it == 0 } }
      }
    }

  @Test
  fun `scripted fixture does not run in desktop live view when level is off`() =
    assertScriptedFixtureBlocked(
      tag = "level-off",
      pool = jsAllowedPool,
      policy = JavaScriptPolicy(level = JavaScriptLevel.Off, gateAllowed = true),
    )

  @Test
  fun `scripted fixture does not run in desktop live view when gate blocks it`() =
    assertScriptedFixtureBlocked(
      tag = "gate-blocked",
      pool = blockedGatePool,
      policy = JavaScriptPolicy(level = JavaScriptLevel.Everywhere, gateAllowed = true),
    )

  private fun assertScriptedFixtureBlocked(
    tag: String,
    pool: WebRendererPool<DesktopWebRenderer>,
    policy: JavaScriptPolicy,
  ) = runComposeUiTest {
    val scriptMarkup = RenderingFixtures.byName("javascript")
      .card["data"]!!.jsonObject["first_mes"]!!.jsonPrimitive.content
    val rendered: RenderedMessage.Rendered = assertIs(MessagePipeline.renderStandalone(scriptMarkup))
    val snapshotRenderer = DesktopSnapshotRenderer(pool)
    val cache = SnapshotCache(SnapshotCacheBudget { SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES })
    val coordinator = LiveWebCoordinator()
    var liveState: LiveWebState? = null
    val liveHost = trackingLiveHost(pool) { liveState = it }

    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        MessageLinkHost {
          Box(Modifier.size(360.dp, 320.dp)) {
            TestTier2SnapshotMessage(
              rendered = rendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              modifier = Modifier.testTag(tag),
              display = WebTierDisplay(
                javaScript = policy,
                blockStates = rememberLocalBlockStates(),
              ),
              renderer = snapshotRenderer,
              cache = cache,
              liveCoordinator = coordinator,
              liveHost = liveHost,
            )
          }
        }
      }
    }

    try {
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { runBlocking { cache.entryCount() } == 1 }
      onNodeWithTag(tag).performClick()
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { liveState is LiveWebState.Active }
      assertEquals(LiveWebState.Active(javaScriptRunning = false), liveState)
      val active = requireNotNull(lastAcquiredRenderer)
      assertEquals(
        "0",
        runBlocking { active.evaluateIdempotentString("document.getElementById('bell-count')?.textContent") },
      )
    } finally {
      coordinator.clear()
      awaitSignal { inUseCount.first { it == 0 } }
    }
  }

  @Test
  fun `link tap inside a desktop live message opens the URL prompt`() = runComposeUiTest {
    val targetUrl = "https://tickets.harbour-ferries.example/live/crossing"
    val markup = """
      <style>.wrap{display:grid;gap:8px;}</style>
      <div class="wrap">
        <div style="height:40px;">Top non-link area</div>
        <a href="$targetUrl" style="display:block;width:300px;height:80px;">Buy live ticket</a>
      </div>
    """.trimIndent()
    val rendered: RenderedMessage.Rendered = assertIs(MessagePipeline.renderStandalone(markup))
    val snapshotRenderer = DesktopSnapshotRenderer(blockedGatePool)
    val cache = SnapshotCache(SnapshotCacheBudget { SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES })
    val coordinator = LiveWebCoordinator()
    var liveState: LiveWebState? = null
    val paintedFrames = Channel<Unit>(Channel.CONFLATED)
    val liveHost = trackingLiveHost(
      pool = blockedGatePool,
      onFramePainted = { paintedFrames.trySend(Unit) },
    ) { liveState = it }
    val promptTitle = runBlocking { getString(Res.string.link_prompt_title) }

    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        MessageLinkHost {
          Box(Modifier.size(360.dp, 320.dp)) {
            TestTier2SnapshotMessage(
              rendered = rendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              modifier = Modifier.testTag("desktop-live-link"),
              renderer = snapshotRenderer,
              cache = cache,
              liveCoordinator = coordinator,
              liveHost = liveHost,
            )
          }
        }
      }
    }

    try {
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { runBlocking { cache.entryCount() } == 1 }
      onNodeWithTag("desktop-live-link").performTouchInput { click(Offset(20f, 10f)) }
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { liveState is LiveWebState.Active }
      waitForIdle()

      onNodeWithTag("desktop-live-link").performTouchInput { click(Offset(80f, 80f)) }
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
        onAllNodes(hasText(promptTitle)).fetchSemanticsNodes().isNotEmpty()
      }
      onNodeWithText(targetUrl, substring = true).assertExists()
    } finally {
      coordinator.clear()
      awaitSignal { inUseCount.first { it == 0 } }
    }
  }

  @Test
  fun `key events reach focused desktop live view and Tab moves focus out`() = runComposeUiTest {
    val markup = """
      <style>.wrap{display:grid;}</style>
      <div class="wrap">
        <input id="live-input" type="text" style="width:260px;height:40px;" />
      </div>
    """.trimIndent()
    val rendered: RenderedMessage.Rendered = assertIs(MessagePipeline.renderStandalone(markup))
    val snapshotRenderer = DesktopSnapshotRenderer(blockedGatePool)
    val cache = SnapshotCache(SnapshotCacheBudget { SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES })
    val coordinator = LiveWebCoordinator()
    var liveState: LiveWebState? = null
    val paintedFrames = Channel<Unit>(Channel.CONFLATED)
    val liveHost = trackingLiveHost(
      pool = blockedGatePool,
      onFramePainted = { paintedFrames.trySend(Unit) },
    ) { liveState = it }

    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        MessageLinkHost {
          Column(Modifier.size(360.dp, 320.dp)) {
            TestTier2SnapshotMessage(
              rendered = rendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              modifier = Modifier.testTag("desktop-live-keys"),
              renderer = snapshotRenderer,
              cache = cache,
              liveCoordinator = coordinator,
              liveHost = liveHost,
            )
            Button(onClick = {}, modifier = Modifier.testTag("after-live")) {
              Text("After")
            }
          }
        }
      }
    }

    try {
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { runBlocking { cache.entryCount() } == 1 }
      onNodeWithTag("desktop-live-keys").performClick()
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { liveState is LiveWebState.Active }
      waitForIdle()

      onNodeWithTag("desktop-live-keys").performTouchInput { click(Offset(80f, 20f)) }
      onNodeWithTag("desktop-live-keys").performKeyInput {
        pressKey(Key.A)
        pressKey(Key.Tab)
      }
      waitForIdle()
      onNodeWithTag("after-live").assertIsFocused()
    } finally {
      coordinator.clear()
      awaitSignal { inUseCount.first { it == 0 } }
    }
  }

  @Test
  fun `wheel scroll reaches scrollable desktop live content`() = runComposeUiTest {
    val markup = """
      <style>.wrap{display:grid;}</style>
      <div class="wrap">
        <div id="scroller" style="height:100px;overflow-y:auto;">
          <div style="height:600px;">Tall scrollable body</div>
        </div>
      </div>
    """.trimIndent()
    val rendered: RenderedMessage.Rendered = assertIs(MessagePipeline.renderStandalone(markup))
    val snapshotRenderer = DesktopSnapshotRenderer(blockedGatePool)
    val cache = SnapshotCache(SnapshotCacheBudget { SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES })
    val coordinator = LiveWebCoordinator()
    var liveState: LiveWebState? = null
    val paintedFrames = Channel<Unit>(Channel.CONFLATED)
    val liveHost = trackingLiveHost(
      pool = blockedGatePool,
      onFramePainted = { paintedFrames.trySend(Unit) },
    ) { liveState = it }

    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        MessageLinkHost {
          Box(Modifier.size(360.dp, 240.dp)) {
            TestTier2SnapshotMessage(
              rendered = rendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              modifier = Modifier.testTag("desktop-live-scroll"),
              renderer = snapshotRenderer,
              cache = cache,
              liveCoordinator = coordinator,
              liveHost = liveHost,
            )
          }
        }
      }
    }

    try {
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { runBlocking { cache.entryCount() } == 1 }
      onNodeWithTag("desktop-live-scroll").performClick()
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { liveState is LiveWebState.Active }
      waitForIdle()

      val active = requireNotNull(lastAcquiredRenderer)
      paintedFrames.tryReceive()
      onNodeWithTag("desktop-live-scroll").performTouchInput { click(Offset(80f, 50f)) }
      onNodeWithTag("desktop-live-scroll").performMouseInput {
        moveTo(Offset(80f, 50f))
        scroll(3f)
      }
      val scrolled = awaitSignal { awaitScrollerMoved(active, paintedFrames) }
      assertTrue(scrolled, "Expected live view wheel scroll to advance #scroller.scrollTop")
    } finally {
      paintedFrames.close()
      coordinator.clear()
      awaitSignal { inUseCount.first { it == 0 } }
    }
  }

  @Test
  fun `chat list still scrolls on wheel over a live message with no inner scroller`() = runComposeUiTest {
    val markup = """<style>.card{display:grid;}</style><div class="card" style="height:120px;">Static live card</div>"""
    val rendered: RenderedMessage.Rendered = assertIs(MessagePipeline.renderStandalone(markup))
    val snapshotRenderer = DesktopSnapshotRenderer(blockedGatePool)
    val cache = SnapshotCache(SnapshotCacheBudget { SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES })
    val coordinator = LiveWebCoordinator()
    var liveState: LiveWebState? = null
    val paintedFrames = Channel<Unit>(Channel.CONFLATED)
    val liveHost = trackingLiveHost(
      pool = blockedGatePool,
      onFramePainted = { paintedFrames.trySend(Unit) },
    ) { liveState = it }
    lateinit var listState: LazyListState

    setContent {
      listState = rememberLazyListState()
      GlorianaTheme(WidthClass.Expanded) {
        MessageLinkHost {
          LazyColumn(
            state = listState,
            modifier = Modifier.size(360.dp, 240.dp).testTag("live-chat-list"),
          ) {
            item(key = "live-card") {
              TestTier2SnapshotMessage(
                rendered = rendered,
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
                modifier = Modifier.testTag("desktop-live-static"),
                renderer = snapshotRenderer,
                cache = cache,
                liveCoordinator = coordinator,
                liveHost = liveHost,
              )
            }
            items(12) { index ->
              Spacer(Modifier.fillMaxWidth().height(80.dp))
              Text("Message $index")
            }
          }
        }
      }
    }

    try {
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { runBlocking { cache.entryCount() } == 1 }
      onNodeWithTag("desktop-live-static").performClick()
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { liveState is LiveWebState.Active }
      waitForIdle()

      onNodeWithTag("desktop-live-static").performMouseInput {
        moveTo(Offset(80f, 50f))
        scroll(3f)
      }
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
        listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
      }
    } finally {
      coordinator.clear()
      awaitSignal { inUseCount.first { it == 0 } }
    }
  }

  @Test
  fun `desktop live message grows with an opened section and shrinks back when it closes`() =
    checkSection(".s{color:inherit;}")

  @Test
  fun `a click just above a summary leaves its section closed, so the next click on the summary opens it`() =
    checkSection(".s{color:inherit;}", clickAboveTheSummaryFirst = true)

  @Test
  fun `visible overflow grows and shrinks even with a fixed root height`() =
    checkSection("html,body{height:60px;overflow:visible}")

  @Test
  fun `oversized expansion stays within the live surface and closes normally`() =
    checkSection(".s div{height:18000px}", oversized = true)

  @Test
  fun `opening and closing a desktop live section tell the list each change they show and end once it settles`() {
    val moves = RecordedMoves()
    checkSection(".s{color:inherit;}", moves = moves)
    val (open, close) = moves.started
    assertTrue(open.ended && close.ended)
    assertEquals(open.shownPx - open.fromPx, moves.changesPx.getValue(0))
    assertEquals(close.shownPx - close.fromPx, moves.changesPx.getValue(1))
    assertEquals(moves.closedPx, close.shownPx)
  }

  @Test
  fun `the closed page sampled from a tap on an open section is the page's height once it closes`() =
    assertSampledClosedPage(".s{color:inherit;}")

  @Test
  fun `the sampled closed page holds for a section with its own padding, border and summary margin`() =
    assertSampledClosedPage(".s{padding:0 10px 6px;border:3px solid}.s summary{margin-bottom:4px}")

  @Test
  fun `the sampled closed page closes every open section that shares the tapped summary`() =
    assertSampledClosedPage(".s{color:inherit;}", twins = true)

  private fun assertSampledClosedPage(css: String, twins: Boolean = false) {
    var measured = ""
    checkSection(css) { live ->
      measured = requireNotNull(live.evaluateIdempotentString(sampledAgainstClosedProbe(twins)))
    }
    val (sampled, closedPage) = measured.split('|').map(String::toFloat)
    assertEquals(closedPage, sampled, absoluteTolerance = 1f, message = measured)
    assertTrue(closedPage > 0f, measured)
  }

  @Test
  fun `the page's extent is the document's own height when it is shorter than the viewport`() {
    var measured = ""
    checkSection(".s{color:inherit;}") { live ->
      measured = requireNotNull(live.evaluateIdempotentString(EXTENT_BELOW_THE_VIEWPORT_PROBE))
    }
    val (extent, bottom, viewport) = measured.split('|').map(String::toFloat)
    assertEquals(bottom, extent, absoluteTolerance = 1f, message = measured)
    assertTrue(extent < viewport, measured)
  }

  @Test
  fun `a page that lost the tapped section's marker does not read as showing the toggle`() {
    var measured = ""
    checkSection(".s{color:inherit;}") { live ->
      measured = requireNotNull(live.evaluateIdempotentString(SHOWS_TAPPED_WITH_AND_WITHOUT_MARKER_PROBE))
    }
    assertEquals("false|true", measured)
  }

  private class RecordedMoves {
    val started = mutableListOf<SectionMove>()
    val changesPx = mutableMapOf<Int, Int>()
    var closedPx = 0
    val anchor = SectionMoveAnchor { fromPx ->
      val index = started.size
      val record = { changePx: Int -> changesPx[index] = changesPx.getOrElse(index) { 0 } + changePx }
      SectionMove(fromPx, onHeightChange = record).also { started += it }
    }
  }

  @Test
  fun `desktop live page moves a section's content with the size transition`() =
    checkSection(".s{color:inherit;}") { live ->
      val probe = """
        [CSS.supports('interpolate-size', 'allow-keywords'),
         getComputedStyle(document.querySelector('details'), '::details-content').transitionProperty].join('|')
      """
      val (sizesKeywords, transitioned) = requireNotNull(live.evaluateIdempotentString(probe)).split('|')
      assertEquals("true", sizesKeywords)
      assertTrue("block-size" in transitioned && "content-visibility" in transitioned, transitioned)
    }

  private fun checkSection(
    css: String,
    oversized: Boolean = false,
    moves: RecordedMoves = RecordedMoves(),
    clickAboveTheSummaryFirst: Boolean = false,
    onLive: suspend (DesktopWebRenderer) -> Unit = {},
  ) = runComposeUiTest {
    val lines = (1..40).joinToString("<br>") { "Status line $it" }
    val markup = """<style>$css</style><details class="s"><summary>Status</summary><div>$lines</div></details>"""
    val rendered: RenderedMessage.Rendered = assertIs(MessagePipeline.renderStandalone(markup))
    val drawn = MutableStateFlow(0)
    val height = MutableStateFlow(0)
    val snapshotRenderer = object : SnapshotRenderer {
      val delegate = DesktopSnapshotRenderer(blockedGatePool)
      override suspend fun render(request: SnapshotRequest): SnapshotResult = delegate.render(request).also {
        val ready = assertIs<SnapshotResult.Ready>(it, "Snapshot failed: $it")
        drawn.value = ready.bitmap.contentHeightPx
      }
    }
    val cache = SnapshotCache(SnapshotCacheBudget { SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES })
    val coordinator = LiveWebCoordinator()
    val liveState = MutableStateFlow<LiveWebState?>(null)
    val pressSamples = Channel<Deferred<String?>>(Channel.UNLIMITED)
    val liveHost = trackingLiveHost(blockedGatePool, { pressSamples.trySend(it) }) { liveState.value = it }
    val tag = "desktop-live-details"

    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        MessageLinkHost {
          LazyColumn(Modifier.size(360.dp, 240.dp)) {
            item {
              CompositionLocalProvider(LocalSectionMoveAnchor provides moves.anchor) {
                TestTier2SnapshotMessage(
                  rendered = rendered,
                  style = GlorianaTheme.type.message,
                  color = GlorianaTheme.colors.text,
                  modifier = Modifier.testTag(tag),
                  contentModifier = Modifier.testTag("section-page").onSizeChanged { height.value = it.height },
                  renderer = snapshotRenderer,
                  cache = cache,
                  liveCoordinator = coordinator,
                  liveHost = liveHost,
                )
              }
            }
          }
        }
      }
    }

    try {
      val snapshotHeight = awaitSignal { drawn.first { it > 0 } }
      awaitSignal { height.first { it == snapshotHeight } }
      onNodeWithTag("section-page").performSemanticsAction(SemanticsActions.OnClick)
      awaitSignal { liveState.first { it is LiveWebState.Active } }
      waitForIdle()
      awaitSignal { height.first { it == snapshotHeight } }
      awaitSignal { onLive(requireNotNull(lastAcquiredRenderer)) }

      openSection(tag, clickAboveTheSummaryFirst, pressSamples)
      val expanded = awaitSignal { height.first { it > snapshotHeight * 3 } }
      if (oversized) assertTrue(expanded < 16_383)
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { moves.started.all { it.ended } }

      tapLiveSection(tag, Offset(40f, 12f), pressSamples)
      awaitSignal { height.first { it == snapshotHeight } }
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { moves.started.all { it.ended } }
      moves.closedPx = snapshotHeight
    } finally {
      pressSamples.close()
      coordinator.clear()
      awaitSignal { inUseCount.first { it == 0 } }
    }
  }

  private fun ComposeUiTest.openSection(
    tag: String,
    clickAboveTheSummaryFirst: Boolean,
    pressSamples: Channel<Deferred<String?>>,
  ) {
    if (clickAboveTheSummaryFirst) {
      val live = requireNotNull(lastAcquiredRenderer)
      val summaryTopCss = awaitSignal { live.evaluateIdempotentString(SUMMARY_TOP_PROBE) }?.toFloatOrNull()
      assertTrue(summaryTopCss != null && summaryTopCss > 0f, "No room above the summary: $summaryTopCss")
      tapLiveSection(tag, Offset(40f, summaryTopCss / 2 * density.density), pressSamples)
    }
    tapLiveSection(tag, Offset(40f, 12f), pressSamples)
  }

  private fun ComposeUiTest.tapLiveSection(
    tag: String,
    offset: Offset,
    pressSamples: Channel<Deferred<String?>>,
  ) {
    mainClock.autoAdvance = false
    onNodeWithTag(tag).performTouchInput { down(offset) }
    val sample = awaitSignal { pressSamples.receive() }
    val result = awaitSignal { sample.await() }
    assertNotNull(result, "Section press sample evaluation failed on $tag at $offset")
    onNodeWithTag(tag).performTouchInput { up() }
    mainClock.autoAdvance = true
  }

  private suspend fun awaitScrollerMoved(
    renderer: DesktopWebRenderer,
    paintedFrames: Channel<Unit>,
  ): Boolean = withTimeoutOrNull(WAIT_TIMEOUT_MS.milliseconds) {
    var scrollTop = renderer.evaluateIdempotentString(SCROLLER_TOP_PROBE)?.toDoubleOrNull() ?: 0.0
    while (scrollTop <= 0.0) {
      paintedFrames.receive()
      scrollTop = renderer.evaluateIdempotentString(SCROLLER_TOP_PROBE)?.toDoubleOrNull() ?: 0.0
    }
    true
  } == true

  private fun <T> ComposeUiTest.awaitSignal(signal: suspend () -> T): T = runBlocking {
    val result = async(Dispatchers.Default) { signal() }
    try {
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { result.isCompleted }
      result.await()
    } finally {
      result.cancel()
    }
  }
}

private val refusingImageFetcher: suspend (String, AllowedWebImages) -> ImageFetchResult = { _, _ ->
  ImageFetchResult.Refused(ImageRefusalReason.NotAllowed)
}

internal fun trackingDesktopJcefPool(
  gate: JavaScriptGate,
  inUseCount: MutableStateFlow<Int>,
  onAcquire: (DesktopWebRenderer) -> Unit = {},
): WebRendererPool<DesktopWebRenderer> {
  val delegate = BoundedWebRendererPool(DesktopJcefConfig.DESKTOP_POOL_CAPACITY) {
    withContext(Dispatchers.IO) {
      createDesktopWebRenderer(fetchImage = refusingImageFetcher, gate = gate)
    }
  }
  return object : WebRendererPool<DesktopWebRenderer> by delegate {
    override suspend fun acquire(dark: Boolean): DesktopWebRenderer =
      delegate.acquire(dark).also {
        inUseCount.update { count -> count + 1 }
        onAcquire(it)
      }

    override suspend fun release(renderer: DesktopWebRenderer) {
      try {
        delegate.release(renderer)
      } finally {
        inUseCount.update { it - 1 }
      }
    }
  }
}

internal fun trackingDesktopLiveHost(
  pool: WebRendererPool<DesktopWebRenderer>,
  onPressSample: (Deferred<String?>) -> Unit = {},
  onFramePainted: () -> Unit = {},
  onState: (LiveWebState) -> Unit,
): LiveWebViewHost {
  val delegate = DesktopLiveWebViewHost(pool, onPressSample, onFramePainted)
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
