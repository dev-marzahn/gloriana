package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.links.MessageLinkHost
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.BoundedWebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.WebRenderer
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.TestTier2SnapshotMessage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.WebTierDisplay
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.link_prompt_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.getString
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private class FakeLiveWebViewHost(
  private val gateAllowed: Boolean = true,
) : LiveWebViewHost {
  override val isSupported: Boolean = true
  var activeMounts: Int = 0
  var totalMounts: Int = 0
  var maxConcurrentMounts: Int = 0
  var lastRequest: LiveWebRequest? = null
  var lastOnLinkTap: ((String) -> Unit)? = null

  @Composable
  override fun Content(
    request: LiveWebRequest,
    initialHeightPx: Int,
    onStateChange: (LiveWebState) -> Unit,
    onLinkTap: (String) -> Unit,
    modifier: Modifier,
  ) {
    val latestCallback by rememberUpdatedState(onStateChange)
    val latestLinkTap by rememberUpdatedState(onLinkTap)
    lastRequest = request
    lastOnLinkTap = { url -> latestLinkTap(url) }
    SideEffect(request) {
      latestCallback(LiveWebState.Active(javaScriptRunning = request.javaScriptRequested && gateAllowed))
    }
    DisposableEffect(request) {
      activeMounts++
      totalMounts++
      if (activeMounts > maxConcurrentMounts) maxConcurrentMounts = activeMounts
      onDispose {
        activeMounts--
      }
    }
    Box(modifier) {
      Text("LIVE:${request.page.html.hashCode()}")
    }
  }
}

@OptIn(ExperimentalTestApi::class)
class LiveWebMessageTest {
  private val firstMarkup = "<style>.a{display:grid;}</style><div class=\"a\">First</div>"
  private val secondMarkup = "<style>.b{display:grid;}</style><div class=\"b\">Second</div>"

  private fun renderWeb(markup: String): RenderedMessage.Rendered =
    assertIs(MessagePipeline.renderStandalone(markup))

  @Test
  fun `coordinator keeps at most one active token and ignores stale deactivate`() {
    val coordinator = LiveWebCoordinator()
    val first = LiveWebToken(LiveOwnerKey.Message(Uuid.random(), 0))
    val second = LiveWebToken(LiveOwnerKey.Message(Uuid.random(), 1))

    assertNull(coordinator.activeToken.value)
    coordinator.activate(first)
    assertSame(first, coordinator.activeToken.value)

    coordinator.activate(second)
    assertSame(second, coordinator.activeToken.value)

    coordinator.deactivate(first)
    assertSame(second, coordinator.activeToken.value)

    coordinator.deactivate(second)
    assertNull(coordinator.activeToken.value)
  }

  @Test
  fun `a pending scripts run follows the latest request and ends on any newer activation`() {
    val coordinator = LiveWebCoordinator()
    val first = LiveOwnerKey.Message(Uuid.random(), 0)
    val second = LiveOwnerKey.Message(Uuid.random(), 0)
    val other = LiveWebToken(LiveOwnerKey.Message(Uuid.random(), 0))

    val firstScriptsSaved = coordinator.goLiveOnceScriptsRun(first)
    coordinator.stopAwaitingScripts(second)
    assertEquals(first, coordinator.awaitingScripts.value?.owner)

    val secondScriptsSaved = coordinator.goLiveOnceScriptsRun(second)
    val pending = coordinator.awaitingScripts.value
    assertEquals(second, pending?.owner)
    firstScriptsSaved(true)
    assertSame(pending, coordinator.awaitingScripts.value)

    coordinator.activate(other)
    secondScriptsSaved(true)
    assertNull(coordinator.awaitingScripts.value)
    assertSame(other, coordinator.activeToken.value)

    val scriptsSavedAfterClear = coordinator.goLiveOnceScriptsRun(first)
    coordinator.clear()
    scriptsSavedAfterClear(true)
    assertNull(coordinator.awaitingScripts.value)
  }

  @Test
  fun `viewport visibility check detects clipped empty bounds`() {
    assertTrue(LiveViewport.isVisible(clippedTopPx = 100f, clippedBottomPx = 300f))
    assertFalse(LiveViewport.isVisible(clippedTopPx = 100f, clippedBottomPx = 100f))
    assertFalse(LiveViewport.isVisible(clippedTopPx = 300f, clippedBottomPx = 100f))
  }

  @Test
  fun `pooled live session goes Active only once loaded and drawn and fails on timeout`() = runBlocking {
    var resetCount = 0
    val pool = BoundedWebRendererPool(capacity = 1) {
      object : WebRenderer {
        override val javaScriptEnabled: Boolean = false
        override suspend fun load(page: WebPage, javaScriptRequested: Boolean, onLinkTap: ((String) -> Unit)?) = Unit
        override suspend fun reset() {
          resetCount++
        }
        override suspend fun destroy() = Unit
      }
    }

    val loadGate = CompletableDeferred<Boolean>()
    val drawnGate = CompletableDeferred<Unit>()
    val states = mutableListOf<LiveWebState>()
    var readyRenderer: WebRenderer? = null
    val gatedSteps = object : LivePageSteps<WebRenderer> {
      override suspend fun loadAndAwait(renderer: WebRenderer) = loadGate.await()

      override fun onReady(renderer: WebRenderer?) {
        readyRenderer = renderer
      }

      override suspend fun awaitShown(renderer: WebRenderer) = drawnGate.await()
    }
    val job = launch { runPooledLiveSession(pool, dark = false, gatedSteps) { states += it } }

    while (states.isEmpty()) kotlinx.coroutines.yield()
    assertEquals(listOf<LiveWebState>(LiveWebState.Loading), states)
    assertNull(readyRenderer)

    loadGate.complete(true)
    while (readyRenderer == null) kotlinx.coroutines.yield()
    assertEquals(listOf<LiveWebState>(LiveWebState.Loading), states)

    drawnGate.complete(Unit)
    while (states.size < 2) kotlinx.coroutines.yield()
    assertEquals(LiveWebState.Active(javaScriptRunning = false), states.last())
    assertTrue(readyRenderer != null)

    job.cancel()
    job.join()
    assertEquals(listOf(LiveWebState.Loading, LiveWebState.Active(javaScriptRunning = false)), states)
    assertNull(readyRenderer)
    assertEquals(1, resetCount)

    val timeoutStates = mutableListOf<LiveWebState>()
    val timedOutSteps = object : LivePageSteps<WebRenderer> {
      override suspend fun loadAndAwait(renderer: WebRenderer) = false

      override fun onReady(renderer: WebRenderer?) {
        readyRenderer = renderer
      }
    }
    runPooledLiveSession(pool, dark = false, timedOutSteps) { timeoutStates += it }
    assertEquals(listOf(LiveWebState.Loading, LiveWebState.Failed), timeoutStates)
    assertNull(readyRenderer)
    assertEquals(2, resetCount)
    pool.close()
  }

  @Test
  fun `pooled live session with Discard policy destroys renderer instead of resetting`() = runBlocking {
    var resetCount = 0
    var destroyedCount = 0
    val discardPool = BoundedWebRendererPool(capacity = 1) {
      object : WebRenderer {
        override val javaScriptEnabled: Boolean = false
        override suspend fun load(page: WebPage, javaScriptRequested: Boolean, onLinkTap: ((String) -> Unit)?) = Unit
        override suspend fun reset() {
          resetCount++
        }
        override suspend fun destroy() {
          destroyedCount++
        }
      }
    }
    val discardStates = mutableListOf<LiveWebState>()
    val timedOutSteps = object : LivePageSteps<WebRenderer> {
      override suspend fun loadAndAwait(renderer: WebRenderer) = false
    }
    runPooledLiveSession(discardPool, dark = false, timedOutSteps, LiveReleasePolicy.Discard) { discardStates += it }
    assertEquals(listOf(LiveWebState.Loading, LiveWebState.Failed), discardStates)
    assertEquals(1, destroyedCount)
    assertEquals(0, resetCount)
    discardPool.close()
  }

  @HeavyUi
  @Test
  fun `live host loading failure deactivates back to snapshot`() = runComposeUiTest {
    val loadGate = CompletableDeferred<Boolean>()
    val rendered = renderWeb(firstMarkup)
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 120), width, 120, 120))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val coordinator = LiveWebCoordinator()
    val slowHost = object : LiveWebViewHost {
      override val isSupported: Boolean = true

      @Composable
      override fun Content(
        request: LiveWebRequest,
        initialHeightPx: Int,
        onStateChange: (LiveWebState) -> Unit,
        onLinkTap: (String) -> Unit,
        modifier: Modifier,
      ) {
        val latest by rememberUpdatedState(onStateChange)
        LaunchedEffect(request) {
          latest(LiveWebState.Loading)
          val ok = loadGate.await()
          latest(if (ok) LiveWebState.Active(false) else LiveWebState.Failed)
        }
        Box(modifier)
      }
    }
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(320.dp, 300.dp)) {
          TestTier2SnapshotMessage(
            rendered = rendered,
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            modifier = Modifier.testTag("slow-live-msg"),
            renderer = renderer,
            cache = cache,
            liveCoordinator = coordinator,
            liveHost = slowHost,
          )
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 1 }
    onNodeWithTag("slow-live-msg").performClick()
    waitUntil(timeoutMillis = 5_000L) { coordinator.activeToken.value != null }

    loadGate.complete(false)
    waitUntil(timeoutMillis = 5_000L) { coordinator.activeToken.value == null }
  }

  @HeavyUi
  @Test
  fun `only one message is live at a time and replacing it snapshots the first again`() = runComposeUiTest {
    val renderCounts = ConcurrentHashMap<String, Int>()
    val firstRendered = renderWeb(firstMarkup)
    val secondRendered = renderWeb(secondMarkup)
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val key = if (request.page.html.contains("First")) "first" else "second"
        renderCounts.compute(key) { _, count -> (count ?: 0) + 1 }
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 100), width, 100, 100))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val coordinator = LiveWebCoordinator()
    val liveHost = FakeLiveWebViewHost(gateAllowed = false)

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column(Modifier.size(320.dp, 500.dp)) {
          TestTier2SnapshotMessage(
            rendered = firstRendered,
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            modifier = Modifier.testTag("first-msg"),
            contentModifier = Modifier.semantics { contentDescription = "First message" },
            renderer = renderer,
            cache = cache,
            liveCoordinator = coordinator,
            liveHost = liveHost,
          )
          TestTier2SnapshotMessage(
            rendered = secondRendered,
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            modifier = Modifier.testTag("second-msg"),
            renderer = renderer,
            cache = cache,
            liveCoordinator = coordinator,
            liveHost = liveHost,
          )
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { renderCounts["first"] == 1 && renderCounts["second"] == 1 }
    assertEquals(0, liveHost.totalMounts)

    val description = onNodeWithContentDescription("First message")
    val snapshotId = description.fetchSemanticsNode().id
    onNodeWithTag("first-msg").performClick()
    waitUntil(timeoutMillis = 5_000L) { liveHost.activeMounts == 1 }

    assertEquals(snapshotId, description.fetchSemanticsNode().id)
    onNodeWithTag("second-msg").performClick()
    waitUntil(timeoutMillis = 5_000L) {
      liveHost.totalMounts == 2 && liveHost.activeMounts == 1
    }
    waitForIdle()
    assertEquals(1, liveHost.activeMounts)
    assertEquals(1, liveHost.maxConcurrentMounts)
    assertEquals(1, renderCounts["first"])
    assertEquals(1, renderCounts["second"])
  }

  @HeavyUi
  @Test
  fun `long press on tier 2 snapshot reaches parent bubble gesture detector`() = runComposeUiTest {
    var longPressed = false
    val rendered = renderWeb(firstMarkup)
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 120), width, 120, 120))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val coordinator = LiveWebCoordinator()
    val liveHost = FakeLiveWebViewHost(gateAllowed = false)

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(
          Modifier
            .size(320.dp, 300.dp)
            .pointerInput(Unit) {
              detectTapGestures(onLongPress = { longPressed = true })
            },
        ) {
          TestTier2SnapshotMessage(
            rendered = rendered,
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            modifier = Modifier.testTag("long-press-snapshot"),
            renderer = renderer,
            cache = cache,
            liveCoordinator = coordinator,
            liveHost = liveHost,
          )
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 1 }
    onNodeWithTag("long-press-snapshot").performTouchInput { longClick() }
    waitForIdle()
    assertTrue(longPressed)
    assertNull(coordinator.activeToken.value)
  }

  @HeavyUi
  @Test
  fun `scrolling a live message away deactivates it and snapshots it again`() = runComposeUiTest {
    var renderCalls = 0
    val rendered = renderWeb(firstMarkup)
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        renderCalls++
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 120), width, 120, 120))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val coordinator = LiveWebCoordinator()
    val liveHost = FakeLiveWebViewHost(gateAllowed = false)
    lateinit var listState: LazyListState

    setContent {
      listState = rememberLazyListState()
      CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 1f)) {
        GlorianaTheme(WidthClass.of(400.dp)) {
          LazyColumn(
            state = listState,
            modifier = Modifier.size(320.dp, 400.dp),
          ) {
            item(key = "web-msg") {
              TestTier2SnapshotMessage(
                rendered = rendered,
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
                modifier = Modifier.testTag("live-scroll-msg"),
                renderer = renderer,
                cache = cache,
                liveCoordinator = coordinator,
                liveHost = liveHost,
              )
            }
            items(20) { index ->
              Spacer(Modifier.fillMaxWidth().height(120.dp))
              Text("Filler $index")
            }
          }
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { renderCalls == 1 }

    onNodeWithTag("live-scroll-msg").performClick()
    waitUntil(timeoutMillis = 5_000L) { liveHost.activeMounts == 1 }

    runBlocking { listState.scrollToItem(15) }
    waitUntil(timeoutMillis = 5_000L) {
      coordinator.activeToken.value == null && liveHost.activeMounts == 0
    }

    runBlocking { listState.scrollToItem(0) }
    waitUntil(timeoutMillis = 5_000L) {
      onAllNodes(hasTestTag("live-scroll-msg")).fetchSemanticsNodes().isNotEmpty()
    }
    waitForIdle()
    assertEquals(0, liveHost.activeMounts)
    assertNull(coordinator.activeToken.value)
    assertEquals(1, renderCalls)

    onNodeWithTag("live-scroll-msg").performClick()
    waitUntil(timeoutMillis = 5_000L) { liveHost.activeMounts == 1 }
    assertNotNull(coordinator.activeToken.value)
  }

  private fun constantSnapshotRenderer(heightPx: Int = 120): SnapshotRenderer = object : SnapshotRenderer {
    override suspend fun render(request: SnapshotRequest): SnapshotResult {
      val width = request.environment.widthPx
      return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, heightPx), width, heightPx, heightPx))
    }
  }

  private fun scriptedFixtureRendered(): RenderedMessage.Rendered =
    renderWeb(RenderingFixtures.byName("javascript").card["data"]!!.jsonObject["first_mes"]!!.jsonPrimitive.content)

  @HeavyUi
  @Test
  fun `scripted fixture requests JS in live view only when level and gate allow it`() = runComposeUiTest {
    val rendered = scriptedFixtureRendered()
    val renderer = constantSnapshotRenderer()
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val coordinator = LiveWebCoordinator()
    val allowedHost = FakeLiveWebViewHost(gateAllowed = true)
    val blockedHost = FakeLiveWebViewHost(gateAllowed = false)
    val allowedKey = LiveOwnerKey.Message(Uuid.random(), 0)
    val levelOffKey = LiveOwnerKey.Message(Uuid.random(), 1)
    val gateOffKey = LiveOwnerKey.Message(Uuid.random(), 2)
    val cases = listOf(
      Triple("js-allowed", JavaScriptPolicy(JavaScriptLevel.Everywhere, gateAllowed = true), allowedHost to allowedKey),
      Triple("js-level-off", JavaScriptPolicy(JavaScriptLevel.Off, gateAllowed = true), allowedHost to levelOffKey),
      Triple(
        "js-gate-off",
        JavaScriptPolicy(JavaScriptLevel.Everywhere, gateAllowed = false),
        blockedHost to gateOffKey,
      ),
    )

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column(Modifier.size(320.dp, 600.dp)) {
          cases.forEach { (tag, policy, hostAndKey) ->
            TestTier2SnapshotMessage(
              rendered = rendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              modifier = Modifier.testTag(tag),
              display = WebTierDisplay(policy, blockStates = rememberLocalBlockStates()),
              renderer = renderer,
              cache = cache,
              liveCoordinator = coordinator,
              liveHost = hostAndKey.first,
              liveOwnerKey = hostAndKey.second,
            )
          }
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } >= 2 }

    onNodeWithTag("js-allowed").performClick()
    waitUntil(timeoutMillis = 5_000L) { allowedHost.activeMounts == 1 }
    assertEquals(true, allowedHost.lastRequest?.javaScriptRequested)
    assertEquals(allowedKey, coordinator.activeToken.value?.ownerKey)

    onNodeWithTag("js-level-off").performClick()
    waitUntil(timeoutMillis = 5_000L) { allowedHost.totalMounts == 2 && allowedHost.activeMounts == 1 }
    assertEquals(false, allowedHost.lastRequest?.javaScriptRequested)
    assertEquals(levelOffKey, coordinator.activeToken.value?.ownerKey)

    onNodeWithTag("js-gate-off").performClick()
    waitUntil(timeoutMillis = 5_000L) { blockedHost.activeMounts == 1 }
    assertEquals(false, blockedHost.lastRequest?.javaScriptRequested)
    assertEquals(gateOffKey, coordinator.activeToken.value?.ownerKey)
  }

  @HeavyUi
  @Test
  fun `run scripts goes live once the scripted snapshot is ready`() = runComposeUiTest {
    val rendered = scriptedFixtureRendered()
    val jsSnapshotStarted = CompletableDeferred<Unit>()
    val jsSnapshotGate = CompletableDeferred<Unit>()
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        if (request.javaScriptRequested) {
          jsSnapshotStarted.complete(Unit)
          jsSnapshotGate.await()
        }
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 120), width, 120, 120))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val coordinator = LiveWebCoordinator()
    val liveHost = FakeLiveWebViewHost(gateAllowed = true)
    var chatScriptsAllowed by mutableStateOf(false)

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(320.dp, 300.dp)) {
          TestTier2SnapshotMessage(
            rendered = rendered,
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            display = WebTierDisplay(
              javaScript = JavaScriptPolicy(
                level = JavaScriptLevel.ChatAfterFirstScript,
                chatScriptsAllowed = chatScriptsAllowed,
                gateAllowed = true,
              ),
              blockStates = rememberLocalBlockStates(),
            ),
            renderer = renderer,
            cache = cache,
            liveCoordinator = coordinator,
            liveHost = liveHost,
          )
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 1 }
    assertEquals(0, liveHost.totalMounts)

    val complete = coordinator.goLiveOnceScriptsRun(LiveOwnerKey.Standalone)
    chatScriptsAllowed = true
    waitUntil(timeoutMillis = 5_000L) { jsSnapshotStarted.isCompleted }
    waitForIdle()
    assertEquals(0, liveHost.totalMounts)
    jsSnapshotGate.complete(Unit)
    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 2 }
    waitForIdle()
    assertEquals(0, liveHost.totalMounts)
    complete(true)
    waitUntil(timeoutMillis = 5_000L) { liveHost.activeMounts == 1 }
    assertEquals(1, liveHost.activeMounts)
    assertEquals(true, liveHost.lastRequest?.javaScriptRequested)
    assertNull(coordinator.awaitingScripts.value)
  }

  @HeavyUi
  @Test
  fun `a pending scripts run ends when its message leaves the screen and cannot fire on its return`() =
    runComposeUiTest {
      val rendered = scriptedFixtureRendered()
      val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
      val coordinator = LiveWebCoordinator()
      val liveHost = FakeLiveWebViewHost(gateAllowed = true)
      val owner = LiveOwnerKey.Message(Uuid.random(), 0)
      var shown by mutableStateOf(true)
      var chatScriptsAllowed by mutableStateOf(false)

      setContent {
        GlorianaTheme(WidthClass.of(400.dp)) {
          Box(Modifier.size(320.dp, 300.dp)) {
            if (shown) {
              TestTier2SnapshotMessage(
                rendered = rendered,
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
                display = WebTierDisplay(
                  javaScript = JavaScriptPolicy(
                    level = JavaScriptLevel.ChatAfterFirstScript,
                    chatScriptsAllowed = chatScriptsAllowed,
                    gateAllowed = true,
                  ),
                  blockStates = rememberLocalBlockStates(),
                ),
                renderer = constantSnapshotRenderer(),
                cache = cache,
                liveCoordinator = coordinator,
                liveHost = liveHost,
                liveOwnerKey = owner,
              )
            }
          }
        }
      }

      waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 1 }
      val finishWrite = coordinator.goLiveOnceScriptsRun(owner)
      waitForIdle()
      assertEquals(owner, coordinator.awaitingScripts.value?.owner)

      shown = false
      waitForIdle()
      assertNull(coordinator.awaitingScripts.value)

      finishWrite(true)
      chatScriptsAllowed = true
      shown = true
      waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 2 }
      waitForIdle()
      assertEquals(0, liveHost.totalMounts)
      assertNull(coordinator.activeToken.value)
    }

  @HeavyUi
  @Test
  fun `a message tapped live while its scripts run is pending ends the pending run`() = runComposeUiTest {
    val rendered = scriptedFixtureRendered()
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val coordinator = LiveWebCoordinator()
    val liveHost = FakeLiveWebViewHost(gateAllowed = true)
    val waiting = LiveOwnerKey.Message(Uuid.random(), 0)
    val tapped = LiveOwnerKey.Message(Uuid.random(), 0)
    val asksFirst =
      JavaScriptPolicy(JavaScriptLevel.ChatAfterFirstScript, chatScriptsAllowed = false, gateAllowed = true)
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column(Modifier.size(320.dp, 600.dp)) {
          listOf("waiting" to waiting, "tapped" to tapped).forEach { (tag, owner) ->
            TestTier2SnapshotMessage(
              rendered = rendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              modifier = Modifier.testTag(tag),
              display = WebTierDisplay(asksFirst, blockStates = rememberLocalBlockStates()),
              renderer = constantSnapshotRenderer(),
              cache = cache,
              liveCoordinator = coordinator,
              liveHost = liveHost,
              liveOwnerKey = owner,
            )
          }
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } >= 1 }
    waitForIdle()
    val scriptsSaved = coordinator.goLiveOnceScriptsRun(waiting)
    onNodeWithTag("tapped").performClick()
    waitUntil(timeoutMillis = 5_000L) { liveHost.activeMounts == 1 }
    scriptsSaved(true)
    waitForIdle()

    assertEquals(tapped, coordinator.activeToken.value?.ownerKey)
    assertNull(coordinator.awaitingScripts.value)
  }

  @HeavyUi
  @Test
  fun `link tap inside a live message opens the URL prompt`() = runComposeUiTest {
    val targetUrl = "https://example.com/live-path"
    val rendered = renderWeb(firstMarkup)
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 120), width, 120, 120))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val coordinator = LiveWebCoordinator()
    val liveHost = FakeLiveWebViewHost(gateAllowed = true)
    val promptTitle = runBlocking { getString(Res.string.link_prompt_title) }

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        MessageLinkHost {
          Box(Modifier.size(320.dp, 300.dp)) {
            TestTier2SnapshotMessage(
              rendered = rendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              modifier = Modifier.testTag("live-link-msg"),
              renderer = renderer,
              cache = cache,
              liveCoordinator = coordinator,
              liveHost = liveHost,
            )
          }
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 1 }
    onNodeWithTag("live-link-msg").performClick()
    waitUntil(timeoutMillis = 5_000L) { liveHost.activeMounts == 1 }

    runOnUiThread { liveHost.lastOnLinkTap?.invoke(targetUrl) }
    waitForIdle()
    onNodeWithText(promptTitle).assertExists()
    onNodeWithText(targetUrl, substring = true).assertExists()
  }

  @Test
  fun `AsyncLazy runs loader once across concurrent callers`() = runBlocking {
    val calls = AtomicInteger(0)
    val gate = CompletableDeferred<Unit>()
    val lazy = AsyncLazy {
      calls.incrementAndGet()
      gate.await()
      "built-once"
    }

    val jobs = List(4) { async { lazy.get() } }
    gate.complete(Unit)
    assertEquals(List(4) { "built-once" }, jobs.awaitAll())
    assertEquals(1, calls.get())
  }

  @Test
  fun `wheel delta accumulator scales small trackpad deltas without blowing up`() {
    val accumulator = WheelDeltaAccumulator(pixelsPerUnit = 40f)
    val smallStepsTotal = (1..20).sumOf { accumulator.accumulatePixels(0.15f) }
    assertEquals(120, smallStepsTotal)

    val tinyStepsTotal = (1..100).sumOf { accumulator.accumulatePixels(0.01f) }
    assertTrue(tinyStepsTotal in 39..40, "Expected ~40 px from 100 * 0.01 steps, got $tinyStepsTotal")

    val upwardTotal = (1..10).sumOf { accumulator.accumulatePixels(-0.1f) }
    assertEquals(-40, upwardTotal)
  }
}
