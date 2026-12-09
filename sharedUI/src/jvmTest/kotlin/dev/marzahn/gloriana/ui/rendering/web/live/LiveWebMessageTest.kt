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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.BoundedWebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.WebRenderer
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.Tier2SnapshotMessage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.web_view_footer
import dev.marzahn.gloriana.ui.resources.web_view_footer_live_scripts_off
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.assertIs

private class FakeLiveWebViewHost(
  private val javaScriptRunning: Boolean = false,
) : LiveWebViewHost {
  override val isSupported: Boolean = true
  var activeMounts: Int = 0
  var totalMounts: Int = 0
  var maxConcurrentMounts: Int = 0

  @Composable
  override fun Content(
    request: LiveWebRequest,
    heightPx: Int,
    onStateChange: (LiveWebState) -> Unit,
    modifier: Modifier,
  ) {
    val latestCallback by rememberUpdatedState(onStateChange)
    LaunchedEffect(request) {
      latestCallback(LiveWebState.Active(javaScriptRunning = javaScriptRunning))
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
    val first = LiveWebToken()
    val second = LiveWebToken()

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
  fun `viewport visibility check detects clipped empty bounds`() {
    assertTrue(LiveViewport.isVisible(clippedTopPx = 100f, clippedBottomPx = 300f))
    assertFalse(LiveViewport.isVisible(clippedTopPx = 100f, clippedBottomPx = 100f))
    assertFalse(LiveViewport.isVisible(clippedTopPx = 300f, clippedBottomPx = 100f))
  }

  @Test
  fun `pooled live session waits for page load before emitting Active and fails on timeout`() = runBlocking {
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
    val states = mutableListOf<LiveWebState>()
    var readyRenderer: WebRenderer? = null
    val job = launch {
      runPooledLiveSession(
        pool = pool,
        prepare = {},
        loadAndAwait = { loadGate.await() },
        onReady = { readyRenderer = it },
        onCleanup = {},
        onStateChange = { states += it },
      )
    }

    while (states.isEmpty()) kotlinx.coroutines.yield()
    assertEquals(listOf<LiveWebState>(LiveWebState.Loading), states)
    assertNull(readyRenderer)

    loadGate.complete(true)
    while (states.size < 2) kotlinx.coroutines.yield()
    assertEquals(LiveWebState.Active(javaScriptRunning = false), states.last())
    assertTrue(readyRenderer != null)

    job.cancel()
    job.join()
    assertNull(readyRenderer)
    assertEquals(1, resetCount)

    val timeoutStates = mutableListOf<LiveWebState>()
    runPooledLiveSession(
      pool = pool,
      prepare = {},
      loadAndAwait = { false },
      onReady = { readyRenderer = it },
      onCleanup = {},
      onStateChange = { timeoutStates += it },
    )
    assertEquals(listOf(LiveWebState.Loading, LiveWebState.Failed), timeoutStates)
    assertNull(readyRenderer)
    assertEquals(2, resetCount)
    pool.close()
  }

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
        heightPx: Int,
        onStateChange: (LiveWebState) -> Unit,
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
    val snapshotFooter = runBlocking { getString(Res.string.web_view_footer) }

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(320.dp, 300.dp)) {
          Tier2SnapshotMessage(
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
    onNodeWithText(snapshotFooter).assertExists()
  }

  @Test
  fun `only one message is live at a time and replacing it snapshots the first again`() = runComposeUiTest {
    val renderCounts = mutableMapOf<String, Int>()
    val firstRendered = renderWeb(firstMarkup)
    val secondRendered = renderWeb(secondMarkup)
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val key = if (request.page.html.contains("First")) "first" else "second"
        renderCounts[key] = (renderCounts[key] ?: 0) + 1
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 100), width, 100, 100))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val coordinator = LiveWebCoordinator()
    val liveHost = FakeLiveWebViewHost(javaScriptRunning = false)
    val liveFooterLabel = runBlocking { getString(Res.string.web_view_footer_live_scripts_off) }
    val snapshotFooter = runBlocking { getString(Res.string.web_view_footer) }

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column(Modifier.size(320.dp, 500.dp)) {
          Tier2SnapshotMessage(
            rendered = firstRendered,
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            modifier = Modifier.testTag("first-msg"),
            renderer = renderer,
            cache = cache,
            liveCoordinator = coordinator,
            liveHost = liveHost,
          )
          Tier2SnapshotMessage(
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
    onAllNodes(hasText(snapshotFooter)).assertCountEquals(2)

    onNodeWithTag("first-msg").performClick()
    waitUntil(timeoutMillis = 5_000L) { liveHost.activeMounts == 1 }
    onAllNodes(hasText(liveFooterLabel)).assertCountEquals(1)
    onAllNodes(hasText(snapshotFooter)).assertCountEquals(1)

    onNodeWithTag("second-msg").performClick()
    waitUntil(timeoutMillis = 5_000L) {
      liveHost.totalMounts == 2 && liveHost.activeMounts == 1
    }
    waitForIdle()
    assertEquals(1, liveHost.activeMounts)
    assertEquals(1, liveHost.maxConcurrentMounts)
    assertEquals(1, renderCounts["first"])
    assertEquals(1, renderCounts["second"])
    onAllNodes(hasText(liveFooterLabel)).assertCountEquals(1)
    onAllNodes(hasText(snapshotFooter)).assertCountEquals(1)
  }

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
    val liveHost = FakeLiveWebViewHost(javaScriptRunning = false)

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(
          Modifier
            .size(320.dp, 300.dp)
            .pointerInput(Unit) {
              detectTapGestures(onLongPress = { longPressed = true })
            },
        ) {
          Tier2SnapshotMessage(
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
    val liveHost = FakeLiveWebViewHost(javaScriptRunning = false)
    val liveScriptsOffLabel = runBlocking { getString(Res.string.web_view_footer_live_scripts_off) }
    val snapshotFooter = runBlocking { getString(Res.string.web_view_footer) }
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
              Tier2SnapshotMessage(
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
    onNodeWithText(snapshotFooter).assertExists()

    onNodeWithTag("live-scroll-msg").performClick()
    waitUntil(timeoutMillis = 5_000L) { liveHost.activeMounts == 1 }
    onNodeWithText(liveScriptsOffLabel).assertExists()

    runBlocking { listState.scrollToItem(15) }
    waitUntil(timeoutMillis = 5_000L) {
      coordinator.activeToken.value == null && liveHost.activeMounts == 0
    }

    runBlocking { listState.scrollToItem(0) }
    waitUntil(timeoutMillis = 5_000L) {
      onAllNodes(hasText(snapshotFooter)).fetchSemanticsNodes().isNotEmpty()
    }
    assertEquals(0, liveHost.activeMounts)
    assertNull(coordinator.activeToken.value)
  }
}
