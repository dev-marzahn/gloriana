package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.fleeksoft.ksoup.Ksoup
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.UnsupportedLiveWebViewHost
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlin.test.Test
import kotlin.test.assertIs

private const val WAIT_TIMEOUT_MS = 5_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class Tier2CoordinatedRevealTest {
  @Test
  fun `a superseded generation still publishes an unchanged target variant and completes the new generation`() =
    runComposeUiTest {
      var open by mutableStateOf(false)
      var unrelated by mutableStateOf(false)
      val slowStarted = CompletableDeferred<Unit>()
      val releaseSlow = CompletableDeferred<Unit>()
      val reveal = SectionReveal(coordinated = true)
      showPair(reveal, slowStarted, releaseSlow) {
        mapOf(BlockKind.Html("Status") to open, BlockKind.Html("Notebook") to unrelated)
      }

      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { shownColor("fast") == Color.Red && shownColor("slow") == Color.Red }

      val first = reveal.begin()!!
      runOnIdle { open = true }
      waitForIdle()
      reveal.seal(first)
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { slowStarted.isCompleted }

      val second = reveal.begin()!!
      runOnIdle { unrelated = true }
      waitForIdle()
      reveal.seal(second)

      releaseSlow.complete(Unit)
      waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) {
        second.isCompleted && shownColor("fast") == Color.Blue && shownColor("slow") == Color.Blue
      }
    }

  private fun ComposeUiTest.showPair(
    reveal: SectionReveal,
    slowStarted: CompletableDeferred<Unit>,
    releaseSlow: CompletableDeferred<Unit>,
    blockStates: () -> Map<BlockKind, Boolean>,
  ) {
    val fast = assertIs<RenderedMessage.Rendered>(
      MessagePipeline.renderStandalone(
        "<style>.c{display:grid;}</style><p>Fast</p><details><summary>Status</summary>One</details>",
      ),
    )
    val slow = assertIs<RenderedMessage.Rendered>(
      MessagePipeline.renderStandalone(
        "<style>.c{display:grid;}</style><p>Slow</p><details><summary>Status</summary>Two</details>",
      ),
    )
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val isOpen = Ksoup.parse(request.page.html).select("details[open]").isNotEmpty()
        if (isOpen && request.page.html.contains("Slow")) {
          slowStarted.complete(Unit)
          releaseSlow.await()
        }
        val color = if (isOpen) Color.Blue else Color.Red
        return SnapshotResult.Ready(solidSnapshot(request.environment.widthPx, color))
      }
    }
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    setContent {
      val anchor = remember(reveal) {
        object : SectionMoveAnchor {
          override val reveal: SectionReveal = reveal
          override fun moving(fromPx: Int): SectionMove = SectionMove(fromPx)
        }
      }
      CompositionLocalProvider(LocalDensity provides Density(1f), LocalSectionMoveAnchor provides anchor) {
        GlorianaTheme(WidthClass.of(400.dp), reducedMotion = true) {
          val states = BlockStates(blockStates()) { _, _ -> }
          Column(Modifier.size(320.dp, 400.dp)) {
            Tier2SnapshotMessage(
              fast, GlorianaTheme.type.message, GlorianaTheme.colors.text, loadImages = false,
              modifier = Modifier.testTag("fast"),
              display = WebTierDisplay(blockStates = states), renderer = renderer, cache = cache,
              liveCoordinator = LiveWebCoordinator(), liveHost = UnsupportedLiveWebViewHost,
            )
            Tier2SnapshotMessage(
              slow, GlorianaTheme.type.message, GlorianaTheme.colors.text, loadImages = false,
              modifier = Modifier.testTag("slow"),
              display = WebTierDisplay(blockStates = states), renderer = renderer, cache = cache,
              liveCoordinator = LiveWebCoordinator(), liveHost = UnsupportedLiveWebViewHost,
            )
          }
        }
      }
    }
  }

  private fun ComposeUiTest.shownColor(tag: String): Color {
    val map = onNodeWithTag(tag).captureToImage().toPixelMap()
    return map[map.width / 2, map.height / 2]
  }

  private fun solidSnapshot(widthPx: Int, color: Color, heightPx: Int = 120): SnapshotBitmap {
    val skia = Bitmap().apply { allocPixels(ImageInfo.makeN32(widthPx, heightPx, ColorAlphaType.PREMUL)) }
    skia.erase(color.toArgb())
    val image: ImageBitmap = Image.makeFromBitmap(skia).use { it.toComposeImageBitmap() }
    return SnapshotBitmap(image, ContentHeight(heightPx, measured = true))
  }
}
