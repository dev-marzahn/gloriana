package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.MessageBody
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.UnsupportedLiveWebViewHost
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.render_error_web_view
import dev.marzahn.gloriana.ui.resources.web_view_footer
import dev.marzahn.gloriana.ui.resources.web_view_footer_scripts_off
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class Tier2SnapshotMessageTest {
  private val webFixture = "<style>.card{display:grid;}</style><div class=\"card\">Harbour</div>"
  private val scriptFixture = "<div id=\"p\">Signal</div><script>document.getElementById('p').textContent='1';</script>"

  private fun renderWeb(markup: String): RenderedMessage.Rendered =
    assertIs(MessagePipeline.renderStandalone(markup))

  @Test
  fun `renders snapshot into cache and shows Web view footer`() = runComposeUiTest {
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
    val footerLabel = runBlocking { getString(Res.string.web_view_footer) }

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
    onNodeWithText(footerLabel).assertExists()

    gate.complete(Unit)
    waitUntil(timeoutMillis = 5_000L) { runBlocking { cache.entryCount() } == 1 }
    onNodeWithText(footerLabel).assertExists()
    assertEquals(1, renderCalls)
  }

  @Test
  fun `scripted message shows scripts off footer`() = runComposeUiTest {
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 96), width, 96, 96))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val scriptsOffLabel = runBlocking { getString(Res.string.web_view_footer_scripts_off) }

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
    onNodeWithText(scriptsOffLabel).assertExists()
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
      val footerLabel = runBlocking { getString(Res.string.web_view_footer) }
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
      onNodeWithText(footerLabel).assertExists()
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
