package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import dev.marzahn.gloriana.ui.rendering.pipeline.sha256Hex
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import kotlin.test.assertTrue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.fleeksoft.ksoup.Ksoup
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.MessageBody
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.UnsupportedLiveWebViewHost
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.render_error_web_view
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.allRenderedTexts
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val MESSAGE = "message"
private const val SNAPSHOT_HEIGHT = 160
private const val SWAP_FRAMES = 30

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class Tier2SnapshotMessageTest {
  private val webFixture = "<style>.card{display:grid;}</style><div class=\"card\">Harbour</div>"
  private val scriptFixture = "<div id=\"p\">Signal</div><script>document.getElementById('p').textContent='1';</script>"

  private fun renderWeb(markup: String): RenderedMessage.Rendered =
    assertIs(MessagePipeline.renderStandalone(markup))

  @Test
  fun `a tapped section keeps the previous height while redrawing then animates unless motion is reduced`() =
    runComposeUiTest {
      val sections = SectionRedraws()
      showSections(sections)
      for (attempt in 1..4) {
        val heights = redraw(sections, attempt) {
          sections.reduced = attempt > 2
          onNodeWithContentDescription("Status").performSemanticsAction(SemanticsActions.OnClick)
        }
        assertEquals(!sections.reduced, heights.any { it in 221..359 }, "$heights")
      }
    }

  @Test
  fun `a section toggled from another message snaps to its new height`() = runComposeUiTest {
    val sections = SectionRedraws()
    showSections(sections)

    val heights = redraw(sections, attempt = 1) { sections.open = true }

    assertEquals(listOf(360), heights.distinct())
  }

  @Test
  fun `a tap whose picture failed to draw does not make a later outside toggle animate`() = runComposeUiTest {
    val sections = SectionRedraws()
    showSections(sections)
    runOnIdle { sections.failsOpen = true }
    onNodeWithContentDescription("Status").performSemanticsAction(SemanticsActions.OnClick)
    waitUntil(timeoutMillis = 5_000L) { sections.started == 2 }
    runOnIdle {
      sections.failsOpen = false
      sections.open = false
    }
    waitUntil(timeoutMillis = 5_000L) { sections.started == 3 && sections.heights.lastOrNull() == 220 }

    val heights = redraw(sections, attempt = 3) { sections.open = true }

    assertEquals(listOf(360), heights.distinct())
  }

  private class SectionRedraws {
    val heights = mutableListOf<Int>()
    var open by mutableStateOf(false)
    var reduced by mutableStateOf(false)
    var failsOpen = false
    var gate = CompletableDeferred(Unit)
    var started = 0
    val cache = SnapshotCache(maxBytes = 1L)
    val coordinator = LiveWebCoordinator()

    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        started++
        gate.await()
        val width = request.environment.widthPx
        val isOpen = Ksoup.parse(request.page.html).select("details[open]").isNotEmpty()
        if (isOpen && failsOpen) return SnapshotResult.Failed
        val height = if (isOpen) 360 else 220
        val summary = SummaryRow(sha256Hex("Status"), isOpen, Rect(0f, 0f, width.toFloat(), 48f), row = 0)
        val bitmap = SnapshotBitmap(ImageBitmap(width, height), width, height, height, summaries = listOf(summary))
        return SnapshotResult.Ready(bitmap)
      }
    }
  }

  private fun ComposeUiTest.redraw(sections: SectionRedraws, attempt: Int, toggle: () -> Unit): List<Int> {
    val previous = sections.heights.last()
    runOnIdle {
      sections.heights.clear()
      sections.gate = CompletableDeferred()
      toggle()
    }
    waitUntil(timeoutMillis = 5_000L) { sections.started == attempt + 1 }
    waitForIdle()
    assertTrue(sections.heights.all { it == previous }, "While rendering: ${sections.heights}")
    sections.gate.complete(Unit)
    val target = if (sections.open) 360 else 220
    waitUntil(timeoutMillis = 5_000L) { sections.heights.lastOrNull() == target }
    return sections.heights.toList()
  }

  private fun ComposeUiTest.showSections(sections: SectionRedraws) {
    val rendered = renderWeb("$webFixture<details><summary>Status</summary>Ready</details>")
    setContent {
      CompositionLocalProvider(LocalDensity provides Density(1f)) {
        GlorianaTheme(WidthClass.of(400.dp), reducedMotion = sections.reduced) {
          val states = BlockStates(mapOf(BlockKind.Html("Status") to sections.open)) { _, open -> sections.open = open }
          Tier2SnapshotMessage(
            rendered, GlorianaTheme.type.message, GlorianaTheme.colors.text, loadImages = false,
            modifier = Modifier.onSizeChanged { sections.heights.add(it.height) },
            display = WebTierDisplay(blockStates = states), renderer = sections.renderer,
            cache = sections.cache, liveCoordinator = sections.coordinator, liveHost = UnsupportedLiveWebViewHost,
          )
        }
      }
    }
    waitUntil(timeoutMillis = 5_000L) { sections.heights.lastOrNull() == 220 }
  }

  @Test
  fun `a toggled section keeps the previous picture on screen until the next one is drawn`() = runComposeUiTest {
    var open by mutableStateOf(false)
    val opened = CompletableDeferred<Unit>()
    var openRequested = false
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val isOpen = Ksoup.parse(request.page.html).select("details[open]").isNotEmpty()
        if (isOpen) {
          openRequested = true
          opened.await()
        }
        return SnapshotResult.Ready(filledSnapshot(request.environment.widthPx, if (isOpen) Color.Blue else Color.Red))
      }
    }
    showPicture(renderer) { open }
    waitUntil(timeoutMillis = 5_000L) { shownColor() == Color.Red }

    runOnIdle { open = true }
    waitUntil(timeoutMillis = 5_000L) { openRequested }
    waitForIdle()
    assertEquals(Color.Red, shownColor())

    opened.complete(Unit)
    waitUntil(timeoutMillis = 5_000L) { shownColor() == Color.Blue }
  }

  @Test
  fun `a section opened from another message blends pictures without exposing the background`() =
    runComposeUiTest {
      var open by mutableStateOf(false)
      val renderer = object : SnapshotRenderer {
        override suspend fun render(request: SnapshotRequest): SnapshotResult {
          val isOpen = Ksoup.parse(request.page.html).select("details[open]").isNotEmpty()
          val color = if (isOpen) Color.Blue else Color.Red
          return SnapshotResult.Ready(filledSnapshot(request.environment.widthPx, color))
        }
      }
      showPicture(renderer) { open }
      waitUntil(timeoutMillis = 5_000L) { shownColor() == Color.Red }

      mainClock.autoAdvance = false
      runOnIdle { open = true }
      val shown = List(SWAP_FRAMES) {
        mainClock.advanceTimeByFrame()
        shownColor()
      }
      mainClock.autoAdvance = true

      assertTrue(shown.all { it.alpha == 1f && it.green == 0f && it.red + it.blue >= 0.99f }, "$shown")
      assertTrue(shown.any { it.red > 0f && it.blue > 0f }, "$shown")
      assertEquals(Color.Blue, shown.last())
    }

  @Test
  fun `a message coming back into view draws its cached picture in its first frame`() = runComposeUiTest {
    var drawing by mutableStateOf(true)
    var shownTimes by mutableIntStateOf(1)
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        if (!drawing) awaitCancellation()
        return SnapshotResult.Ready(filledSnapshot(request.environment.widthPx, Color.Red))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val rendered = renderWeb(webFixture)
    setContent {
      CompositionLocalProvider(LocalDensity provides Density(1f)) {
        GlorianaTheme(WidthClass.of(400.dp)) {
          Box(Modifier.size(320.dp, 400.dp)) {
            key(shownTimes) {
              Tier2SnapshotMessage(
                rendered, GlorianaTheme.type.message, GlorianaTheme.colors.text, loadImages = false,
                modifier = Modifier.testTag(MESSAGE), renderer = renderer, cache = cache,
                liveCoordinator = LiveWebCoordinator(), liveHost = UnsupportedLiveWebViewHost,
              )
            }
          }
        }
      }
    }
    waitUntil(timeoutMillis = 5_000L) { shownColor() == Color.Red }

    mainClock.autoAdvance = false
    runOnIdle {
      drawing = false
      shownTimes = 2
    }
    mainClock.advanceTimeByFrame()

    assertEquals(Color.Red, shownColor())
  }

  @Test
  fun `a shared toggle keeps the visible second tile until its replacement arrives`() = runComposeUiTest {
    var open by mutableStateOf(false)
    val requested = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val expanded = Ksoup.parse(request.page.html).select("details[open]").isNotEmpty()
        if (expanded && request.offsetYPx == 2048) {
          requested.complete(Unit)
          release.await()
        }
        val color = if (expanded) Color.Blue else Color.Red
        return SnapshotResult.Ready(tiledSnapshot(request.environment.widthPx, request.offsetYPx, color))
      }
    }
    val scroll = ScrollState(0)
    showPicture(renderer, scroll) { open }
    waitUntil(timeoutMillis = 5_000L) { scroll.maxValue == 5744 }
    runOnIdle { scroll.dispatchRawDelta(2200f) }
    waitUntil(timeoutMillis = 5_000L) { shownColor() == Color.Red }
    runOnIdle { open = true }
    waitUntil(timeoutMillis = 5_000L) { requested.isCompleted }
    waitForIdle()
    assertEquals(Color.Red, shownColor())
    release.complete(Unit)
    waitUntil(timeoutMillis = 5_000L) { shownColor() == Color.Blue }
  }

  @Test
  fun `a failing replacement tile shows the fallback instead of keeping the old picture`() = runComposeUiTest {
    val errorLine = runBlocking { getString(Res.string.render_error_web_view) }
    var open by mutableStateOf(false)
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val expanded = Ksoup.parse(request.page.html).select("details[open]").isNotEmpty()
        if (expanded && request.offsetYPx == 2048) return SnapshotResult.Failed
        val color = if (expanded) Color.Blue else Color.Red
        return SnapshotResult.Ready(tiledSnapshot(request.environment.widthPx, request.offsetYPx, color))
      }
    }
    val scroll = ScrollState(0)
    showPicture(renderer, scroll) { open }
    waitUntil(timeoutMillis = 5_000L) { scroll.maxValue == 5744 }
    runOnIdle { scroll.dispatchRawDelta(2200f) }
    waitUntil(timeoutMillis = 5_000L) { shownColor() == Color.Red }

    runOnIdle { open = true }

    waitUntil(timeoutMillis = 5_000L) {
      onAllNodes(hasText(errorLine)).fetchSemanticsNodes().isNotEmpty()
    }
    onNodeWithText(errorLine).assertExists()
  }

  private fun tiledSnapshot(width: Int, offsetYPx: Int, color: Color): SnapshotBitmap {
    val image = ImageBitmap(width, 2048)
    Canvas(image).drawRect(0f, 0f, width.toFloat(), 2048f, Paint().apply { this.color = color })
    return SnapshotBitmap(image, width, 2048, 6144, offsetYPx)
  }

  private fun ComposeUiTest.showPicture(renderer: SnapshotRenderer, scroll: ScrollState? = null, open: () -> Boolean) {
    val rendered = renderWeb("$webFixture<details><summary>Status</summary>Ready</details>")
    setContent {
      CompositionLocalProvider(LocalDensity provides Density(1f)) {
        GlorianaTheme(WidthClass.of(400.dp)) {
          val states = BlockStates(mapOf(BlockKind.Html("Status") to open())) { _, _ -> }
          val viewport = Modifier.size(320.dp, 400.dp)
          Box(if (scroll == null) viewport else viewport.testTag(MESSAGE).verticalScroll(scroll)) {
            Tier2SnapshotMessage(
              rendered, GlorianaTheme.type.message, GlorianaTheme.colors.text, loadImages = false,
              modifier = if (scroll == null) Modifier.testTag(MESSAGE) else Modifier,
              display = WebTierDisplay(blockStates = states), renderer = renderer,
              cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L),
              liveCoordinator = LiveWebCoordinator(), liveHost = UnsupportedLiveWebViewHost,
            )
          }
        }
      }
    }
  }

  private fun ComposeUiTest.shownColor(): Color {
    val pixels = onNodeWithTag(MESSAGE).captureToImage().toPixelMap()
    return pixels[pixels.width / 2, pixels.height / 2]
  }

  private fun filledSnapshot(width: Int, color: Color): SnapshotBitmap {
    val image = ImageBitmap(width, SNAPSHOT_HEIGHT)
    Canvas(image).drawRect(0f, 0f, width.toFloat(), SNAPSHOT_HEIGHT.toFloat(), Paint().apply { this.color = color })
    return SnapshotBitmap(image, width, SNAPSHOT_HEIGHT, SNAPSHOT_HEIGHT)
  }

  @Test
  fun `renders snapshot into cache with no footer about how it is drawn`() = runComposeUiTest {
    val gate = CompletableDeferred<Unit>()
    var renderCalls = 0
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        renderCalls++
        gate.await()
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 120), width, 120, 120))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(320.dp, 400.dp)) {
          TestTier2SnapshotMessage(
            rendered = renderWeb(webFixture),
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            renderer = renderer,
            cache = cache,
            liveCoordinator = LiveWebCoordinator(),
            liveHost = UnsupportedLiveWebViewHost,
          )
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { renderCalls == 1 }
    assertEquals(emptyList(), allRenderedTexts())

    gate.complete(Unit)
    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 1 }
    waitForIdle()
    assertEquals(emptyList(), allRenderedTexts())
    assertEquals(1, renderCalls)
  }

  @Test
  fun `scripted message with scripts off draws no footer`() = runComposeUiTest {
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 96), width, 96, 96))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(320.dp, 400.dp)) {
          TestTier2SnapshotMessage(
            rendered = renderWeb(scriptFixture),
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            renderer = renderer,
            cache = cache,
            liveCoordinator = LiveWebCoordinator(),
            liveHost = UnsupportedLiveWebViewHost,
          )
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 1 }
    waitForIdle()
    assertEquals(emptyList(), allRenderedTexts())
  }

  @Test
  fun `theme font scale and width changes drop the cache and re-render`() = runComposeUiTest {
    val seenEnvironments = mutableListOf<SnapshotEnvironment>()
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        seenEnvironments += request.environment
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 80), width, 80, 80))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val rendered = renderWeb(webFixture)
    var dark by mutableStateOf(false)
    var fontScale by mutableFloatStateOf(1f)
    var widthDp by mutableStateOf(300.dp)

    setContent {
      CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = fontScale)) {
        GlorianaTheme(WidthClass.of(400.dp), dark = dark) {
          Box(Modifier.size(widthDp, 400.dp)) {
            TestTier2SnapshotMessage(
              rendered = rendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              renderer = renderer,
              cache = cache,
              liveCoordinator = LiveWebCoordinator(),
              liveHost = UnsupportedLiveWebViewHost,
            )
          }
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { seenEnvironments.size == 1 }

    dark = true
    waitUntil(timeoutMillis = 5_000L) { seenEnvironments.size == 2 }

    fontScale = 1.3f
    waitUntil(timeoutMillis = 5_000L) { seenEnvironments.size == 3 }

    widthDp = 360.dp
    waitUntil(timeoutMillis = 5_000L) { seenEnvironments.size == 4 }

    assertEquals(false, seenEnvironments[0].theme.dark)
    assertEquals(true, seenEnvironments[1].theme.dark)
    assertEquals(seenEnvironments[0].fontSizeCssPx * 1.3f, seenEnvironments[2].fontSizeCssPx, 0.01f)
    assertEquals(360, seenEnvironments[3].widthPx)
    assertEquals(1, runBlocking { cache.entryCount() })
  }

  @Test
  fun `user and character bubbles with different colours stay cached together`() = runComposeUiTest {
    var renderCalls = 0
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        renderCalls++
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 80), width, 80, 80))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val charRendered = renderWeb("<style>.a{display:grid;}</style><div class=\"a\">One</div>")
    val userRendered = renderWeb("<style>.b{display:grid;}</style><div class=\"b\">Two</div>")

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        val chat = GlorianaTheme.chat
        Column(Modifier.size(320.dp, 400.dp)) {
          TestTier2SnapshotMessage(
            rendered = charRendered,
            style = GlorianaTheme.type.message,
            color = chat.characterBubble.content,
            renderer = renderer,
            cache = cache,
            liveCoordinator = LiveWebCoordinator(),
            liveHost = UnsupportedLiveWebViewHost,
          )
          TestTier2SnapshotMessage(
            rendered = userRendered,
            style = GlorianaTheme.type.message,
            color = chat.userBubble.content,
            renderer = renderer,
            cache = cache,
            liveCoordinator = LiveWebCoordinator(),
            liveHost = UnsupportedLiveWebViewHost,
          )
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 2 }
    waitForIdle()
    assertEquals(2, renderCalls)
    assertEquals(2, runBlocking { cache.entryCount() })
  }

  @Test
  fun `failed snapshot shows raw text and web view error line`() = runComposeUiTest {
    val errorLine = runBlocking { getString(Res.string.render_error_web_view) }
    val failingRenderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult = SnapshotResult.Failed
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(320.dp, 400.dp)) {
          TestTier2SnapshotMessage(
            rendered = renderWeb(webFixture),
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            renderer = failingRenderer,
            cache = cache,
            liveCoordinator = LiveWebCoordinator(),
            liveHost = UnsupportedLiveWebViewHost,
          )
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) {
      onAllNodes(hasText(errorLine)).fetchSemanticsNodes().isNotEmpty()
    }
    onNodeWithText(webFixture).assertExists()
    onNodeWithText(errorLine).assertExists()
  }

  @Test
  fun `unavailable platform renderer shows raw text without error line`() = runComposeUiTest {
    val errorLine = runBlocking { getString(Res.string.render_error_web_view) }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)

    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Box(Modifier.size(320.dp, 400.dp)) {
          TestTier2SnapshotMessage(
            rendered = renderWeb(webFixture),
            style = GlorianaTheme.type.message,
            color = GlorianaTheme.colors.text,
            renderer = UnsupportedSnapshotRenderer,
            cache = cache,
            liveCoordinator = LiveWebCoordinator(),
            liveHost = UnsupportedLiveWebViewHost,
          )
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) {
      onAllNodes(hasText(webFixture)).fetchSemanticsNodes().isNotEmpty()
    }
    onNodeWithText(webFixture).assertExists()
    onAllNodes(hasText(errorLine)).assertCountEquals(0)
  }

  @Test
  fun `MessageBody default webTier plugs into Koin SnapshotRenderer and SnapshotCache`() = runComposeUiTest {
    LiveLibrary.use { library ->
      var renderCalls = 0
      library.snapshotRenderer = object : SnapshotRenderer {
        override suspend fun render(request: SnapshotRequest): SnapshotResult {
          renderCalls++
          val width = request.environment.widthPx
          return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 96), width, 96, 96))
        }
      }

      setContent {
        library.Show {
          GlorianaTheme(WidthClass.of(400.dp)) {
            Box(Modifier.size(320.dp, 400.dp)) {
              MessageBody(
                rendered = renderWeb(webFixture),
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
              )
            }
          }
        }
      }

      waitUntil(timeoutMillis = 5_000L) { renderCalls == 1 }
    }
  }

  @Test
  fun `toggling ImageLoading re-renders web tier message both ways without restart`() = runComposeUiTest {
    LiveLibrary.use { library ->
      val seenLoadImages = mutableListOf<Boolean>()
      library.snapshotRenderer = object : SnapshotRenderer {
        override suspend fun render(request: SnapshotRequest): SnapshotResult {
          seenLoadImages += request.environment.loadImages
          val width = request.environment.widthPx
          return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 96), width, 96, 96))
        }
      }

      setContent {
        library.Show {
          GlorianaTheme(WidthClass.of(400.dp)) {
            Box(Modifier.size(320.dp, 400.dp)) {
              MessageBody(
                rendered = renderWeb(webFixture),
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
              )
            }
          }
        }
      }

      waitUntil(timeoutMillis = 5_000L) { seenLoadImages.size == 1 }
      assertEquals(listOf(false), seenLoadImages)

      runBlocking { library.koin.get<ImageLoading>().allow(true) }
      waitUntil(timeoutMillis = 5_000L) { seenLoadImages.size == 2 }
      assertEquals(listOf(false, true), seenLoadImages)

      runBlocking { library.koin.get<ImageLoading>().allow(false) }
      waitUntil(timeoutMillis = 5_000L) { seenLoadImages.size == 3 }
      assertEquals(listOf(false, true, false), seenLoadImages)
    }
  }

  @Test
  fun `opening web tier message with ImageLoading already on renders once without cache churn`() = runComposeUiTest {
    LiveLibrary.use { library ->
      runBlocking { library.koin.get<ImageLoading>().allow(true) }
      val seenLoadImages = mutableListOf<Boolean>()
      library.snapshotRenderer = object : SnapshotRenderer {
        override suspend fun render(request: SnapshotRequest): SnapshotResult {
          seenLoadImages += request.environment.loadImages
          val width = request.environment.widthPx
          return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 96), width, 96, 96))
        }
      }

      setContent {
        library.Show {
          GlorianaTheme(WidthClass.of(400.dp)) {
            Box(Modifier.size(320.dp, 400.dp)) {
              MessageBody(
                rendered = renderWeb(webFixture),
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
              )
            }
          }
        }
      }

      waitUntil(timeoutMillis = 5_000L) { seenLoadImages.size == 1 }
      waitForIdle()
      assertEquals(listOf(true), seenLoadImages)
    }
  }
}
