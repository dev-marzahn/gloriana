package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.links.MessageLinkHost
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebRequest
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebState
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.link_prompt_open
import dev.marzahn.gloriana.ui.resources.link_prompt_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class SnapshotLinkRectsTest {
  private val sampleUrl = "https://tickets.harbour-ferries.example/night/crossing"

  @Test
  fun parsesLinesAndFiltersNonHttpUrlsAndMalformedInput() {
    val raw = listOf(
      listOf(10, 20, 110, 50, sampleUrl),
      listOf(0, 0, 50, 50, "javascript:alert(1)"),
      listOf(0, 0, 50, 50, "http:foo"),
      listOf(10, 10, 10, 20, "https://example.org/zero"),
    ).joinToString("\n") { fields -> fields.joinToString("\t") }

    val targets = SnapshotLinkRects.parseLines(raw, density = 2f)
    assertEquals(listOf(SnapshotLinkRect(sampleUrl, 20f, 40f, 220f, 100f)), targets.links)
    assertEquals(emptyList(), SnapshotLinkRects.parseLines(null, density = 2f).links)
    assertEquals(emptyList(), SnapshotLinkRects.parseLines("", density = 2f).links)
  }

  @HeavyUi
  @Test
  fun tappingLinkRectOnSnapshotShowsUrlPromptWhileTapElsewhereGoesLive() = runComposeUiTest {
    val rendered = assertIs<RenderedMessage.Rendered>(
      MessagePipeline.renderStandalone(
        """<style>.a{display:grid;}</style><div class="a"><a href="$sampleUrl">Buy ticket</a></div>""",
      ),
    )
    val linkRect = SnapshotLinkRect(sampleUrl, leftPx = 10f, topPx = 10f, rightPx = 150f, bottomPx = 60f)
    var renderCalls = 0
    val renderer = fixedLinkRenderer(linkRect) { renderCalls++ }
    val cache = SnapshotCache(maxBytes = 1024L * 1024L)
    val coordinator = LiveWebCoordinator()
    var liveMounts = 0
    val liveHost = countingLiveHost { liveMounts++ }
    val opened = mutableListOf<String>()
    val spy = spyUriHandler(opened)
    val title = runBlocking { getString(Res.string.link_prompt_title) }
    val open = runBlocking { getString(Res.string.link_prompt_open) }

    setContent {
      CompositionLocalProvider(
        LocalDensity provides Density(density = 1f, fontScale = 1f),
        LocalUriHandler provides spy,
      ) {
        GlorianaTheme(WidthClass.of(900.dp)) {
          MessageLinkHost {
            Box(Modifier.size(320.dp, 300.dp)) {
              TestTier2SnapshotMessage(
                rendered = rendered,
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
                modifier = Modifier.testTag("web-snapshot"),
                renderer = renderer,
                cache = cache,
                liveCoordinator = coordinator,
                liveHost = liveHost,
              )
            }
          }
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { renderCalls == 1 }

    val actions = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
      .fetchSemanticsNode()
      .config[SemanticsActions.CustomActions]
    assertEquals(listOf(sampleUrl), actions.map { it.label })

    onNodeWithTag("web-snapshot").performTouchInput { click(Offset(50f, 30f)) }
    waitForIdle()

    assertNull(coordinator.activeToken.value)
    assertEquals(0, liveMounts)
    onNodeWithText(title).assertExists()
    onNodeWithText(sampleUrl).assertExists()

    onNodeWithText(open).performClick()
    waitForIdle()
    assertEquals(listOf(sampleUrl), opened)
    onNodeWithText(title).assertDoesNotExist()

    onNodeWithTag("web-snapshot").performTouchInput { click(Offset(250f, 120f)) }
    waitUntil(timeoutMillis = 5_000L) { coordinator.activeToken.value != null && liveMounts == 1 }
    assertNotNull(coordinator.activeToken.value)
    onNodeWithText(title).assertDoesNotExist()
  }

  private fun fixedLinkRenderer(
    linkRect: SnapshotLinkRect,
    onRender: () -> Unit,
  ): SnapshotRenderer = object : SnapshotRenderer {
    override suspend fun render(request: SnapshotRequest): SnapshotResult {
      onRender()
      return SnapshotResult.Ready(
        SnapshotBitmap(
          image = ImageBitmap(request.environment.widthPx, 160),
          widthPx = request.environment.widthPx,
          heightPx = 160,
          contentHeightPx = 160,
          links = listOf(linkRect),
        ),
      )
    }
  }

  private fun spyUriHandler(opened: MutableList<String>): UriHandler = object : UriHandler {
    override fun openUri(uri: String) {
      opened += uri
    }
  }

  private fun countingLiveHost(onMount: () -> Unit): LiveWebViewHost = object : LiveWebViewHost {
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
        onMount()
        latest(LiveWebState.Active(javaScriptRunning = false))
      }
    }
  }
}
