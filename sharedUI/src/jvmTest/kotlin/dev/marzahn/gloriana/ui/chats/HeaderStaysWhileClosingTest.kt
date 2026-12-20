package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.fleeksoft.ksoup.Ksoup
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.sha256Hex
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.UnsupportedLiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SummaryRow
import dev.marzahn.gloriana.ui.rendering.web.snapshots.Tier2SnapshotMessage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.WebTierDisplay
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val OPEN_PX = 360
private const val CLOSED_PX = 220
private const val FILLER_PX = 400

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class HeaderStaysWhileClosingTest {
  private class Frame(val topPx: Float, val heightPx: Int)

  private class Section {
    val frames = mutableListOf<Frame>()
    var open by mutableStateOf(true)
    var reduced by mutableStateOf(false)
    val cache = SnapshotCache(maxBytes = 1L)
    val coordinator = LiveWebCoordinator()

    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val width = request.environment.widthPx
        val isOpen = Ksoup.parse(request.page.html).select("details[open]").isNotEmpty()
        val height = if (isOpen) OPEN_PX else CLOSED_PX
        val summary = SummaryRow(sha256Hex("Status"), isOpen, Rect(0f, 0f, width.toFloat(), 48f), row = 0)
        val bitmap = SnapshotBitmap(ImageBitmap(width, height), width, height, height, summaries = listOf(summary))
        return SnapshotResult.Ready(bitmap)
      }
    }
  }

  @Test
  fun `closing a section in a message above the list end keeps its header where it was`() = runComposeUiTest {
    val section = showInList(messageIndex = 1, scrolledPx = 200)

    val frames = close(section)

    val eased = frames.filter { it.heightPx in CLOSED_PX + 1 until OPEN_PX }
    assertTrue(eased.isNotEmpty(), "no eased frames: ${frames.map { it.heightPx }}")
    val before = frames.first().topPx
    assertTrue(frames.all { it.topPx == before }, "header tops ${frames.map { it.topPx }}")
  }

  @Test
  fun `closing a section in the latest message at the list end moves its header down by exactly the shrink`() =
    runComposeUiTest {
      val section = showInList(messageIndex = 0, scrolledPx = 0)

      val frames = close(section)

      val before = frames.first()
      frames.forEach { frame ->
        assertEquals(before.topPx + (before.heightPx - frame.heightPx), frame.topPx, "at height ${frame.heightPx}")
      }
      assertEquals(CLOSED_PX, frames.last().heightPx)
    }

  @Test
  fun `opening a section in the latest message at the list end keeps its header where it was`() =
    runComposeUiTest {
      val section = showInList(messageIndex = 0, scrolledPx = 0, open = false)

      val frames = toggle(section, until = OPEN_PX)

      val before = frames.first().topPx
      assertTrue(frames.all { it.topPx == before }, "header tops ${frames.map { it.topPx }}")
    }

  @Test
  fun `under reduced motion opening keeps the header too`() = runComposeUiTest {
    val section = showInList(messageIndex = 1, scrolledPx = 200, reduced = true, open = false)

    val frames = toggle(section, until = OPEN_PX)

    val before = frames.first().topPx
    assertTrue(frames.all { it.topPx == before }, "header tops ${frames.map { it.topPx }}")
  }

  @Test
  fun `under reduced motion the header stays put too`() = runComposeUiTest {
    val section = showInList(messageIndex = 1, scrolledPx = 200, reduced = true)

    val frames = close(section)

    val before = frames.first().topPx
    assertTrue(frames.all { it.topPx == before }, "header tops ${frames.map { it.topPx }}")
    assertEquals(CLOSED_PX, frames.last().heightPx)
  }

  @Test
  fun `the picture being closed away is not read out next to the closed one`() = runComposeUiTest {
    val section = showInList(messageIndex = 1, scrolledPx = 200)
    mainClock.autoAdvance = false

    onNodeWithContentDescription("Status").performSemanticsAction(SemanticsActions.OnClick)
    repeat(FRAMES_TO_CLOSE) {
      mainClock.advanceTimeByFrame()
      onAllNodesWithContentDescription("Status").assertCountEquals(1)
    }
    mainClock.autoAdvance = true
    waitUntil(timeoutMillis = 5_000L) { section.frames.lastOrNull()?.heightPx == CLOSED_PX }
  }

  private fun ComposeUiTest.close(section: Section): List<Frame> = toggle(section, until = CLOSED_PX)

  private fun ComposeUiTest.toggle(section: Section, until: Int): List<Frame> {
    val before = section.frames.last()
    runOnIdle { section.frames.clear() }
    section.frames.add(before)
    onNodeWithContentDescription("Status").performSemanticsAction(SemanticsActions.OnClick)
    waitUntil(timeoutMillis = 5_000L) { section.frames.last().heightPx == until }
    waitForIdle()
    return section.frames.toList()
  }

  private fun ComposeUiTest.showInList(
    messageIndex: Int,
    scrolledPx: Int,
    reduced: Boolean = false,
    open: Boolean = true,
  ): Section {
    val section = Section().also {
      it.reduced = reduced
      it.open = open
    }
    val rendered = assertIs<RenderedMessage.Rendered>(
      MessagePipeline.renderStandalone("<div>Harbour</div><details><summary>Status</summary>Ready</details>"),
    )
    setContent {
      CompositionLocalProvider(LocalDensity provides Density(1f)) {
        GlorianaTheme(WidthClass.of(400.dp), reducedMotion = section.reduced) {
          val list = rememberLazyListState(initialFirstVisibleItemScrollOffset = scrolledPx)
          val moves = rememberSectionMoves(list)
          val states = BlockStates(mapOf(BlockKind.Html("Status") to section.open)) { _, open -> section.open = open }
          LazyColumn(Modifier.width(400.dp).height(600.dp), state = list, reverseLayout = true) {
            items(count = 4, key = { it }) { index ->
              if (index == messageIndex) {
                KeepHeaderWhileSectionsMove(moves, rowKey = index) {
                  Tier2SnapshotMessage(
                    rendered, GlorianaTheme.type.message, GlorianaTheme.colors.text, loadImages = false,
                    modifier = Modifier.onGloballyPositioned {
                      section.frames.add(Frame(it.positionInRoot().y, it.size.height))
                    },
                    display = WebTierDisplay(blockStates = states), renderer = section.renderer,
                    cache = section.cache, liveCoordinator = section.coordinator,
                    liveHost = UnsupportedLiveWebViewHost,
                  )
                }
              } else {
                Box(Modifier.fillMaxWidth().height(FILLER_PX.dp))
              }
            }
          }
        }
      }
    }
    val shownAt = if (open) OPEN_PX else CLOSED_PX
    waitUntil(timeoutMillis = 5_000L) { section.frames.lastOrNull()?.heightPx == shownAt }
    waitForIdle()
    return section
  }
}

private const val FRAMES_TO_CLOSE = 40
