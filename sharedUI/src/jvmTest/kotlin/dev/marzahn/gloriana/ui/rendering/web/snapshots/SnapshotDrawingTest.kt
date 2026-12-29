package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val CONTENT_HEIGHT_PX = 30
private const val LATER_PART_OFFSET_PX = 10

@OptIn(ExperimentalCoroutinesApi::class)
class SnapshotDrawingTest {
  @Test
  fun `a loaded page that never answers fails the picture at the limit`() = runTest {
    assertFailsAtTheLimit(unansweredAfter = PageStep.Loaded, wait = "initial")
  }

  @Test
  fun `a later part that never answers once laid out fails the picture at the limit`() = runTest {
    assertFailsAtTheLimit(unansweredAfter = PageStep.LaidOut, wait = "offset")
  }

  @Test
  fun `a scrolled page that never answers fails the picture at the limit`() = runTest {
    assertFailsAtTheLimit(unansweredAfter = PageStep.Scrolled, wait = "scrolled")
  }

  @Test
  fun `a drawn page that never answers fails the picture at the limit`() = runTest {
    assertFailsAtTheLimit(unansweredAfter = PageStep.Drawn, wait = "drawn")
  }

  @Test
  fun `a later part of a page that paints slowly is drawn`() = runTest {
    val page = object : FakePage() {
      override fun requestVisualState(onReached: () -> Unit) {
        launch {
          delay(5.seconds)
          onReached()
        }
      }
    }

    val result = SnapshotDrawing(page, requestAt(LATER_PART_OFFSET_PX)).draw()

    assertEquals(CONTENT_HEIGHT_PX - LATER_PART_OFFSET_PX, assertIs<SnapshotResult.Ready>(result).bitmap.heightPx)
  }

  @Test
  fun `a page whose height isn't read in time fails the picture`() = runTest {
    val page = FakePage(extent = PageRead.TimedOut)

    val result = SnapshotDrawing(page, requestAt(offsetYPx = 0)).draw()

    assertEquals(SnapshotResult.Failed("Timed out reading the page's height"), result)
  }

  @Test
  fun `a page that answers without a height and stops painting fails the picture at once`() = runTest {
    var paints = 0
    val page = object : FakePage(extent = PageRead.Value(null)) {
      override fun requestVisualState(onReached: () -> Unit) {
        if (paints++ == 0) onReached()
      }
    }
    val drawing = backgroundScope.async { SnapshotDrawing(page, requestAt(offsetYPx = 0)).draw() }

    runCurrent()

    assertTrue(drawing.isCompleted, "The drawing kept waiting for a height")
    assertEquals(SnapshotResult.Failed("The page answered without a height"), drawing.getCompleted())
  }

  @Test
  fun `an empty page is a measured picture`() = runTest {
    val result = SnapshotDrawing(FakePage(extent = PageRead.Value("0")), requestAt(offsetYPx = 0)).draw()

    assertTrue(assertIs<SnapshotResult.Ready>(result).bitmap.content.measured)
  }

  @Test
  fun `the first part is drawn without waiting between layout and scroll`() = runTest {
    val page = FakePage(unansweredAfter = PageStep.LaidOut)

    val result = SnapshotDrawing(page, requestAt(offsetYPx = 0)).draw()

    assertEquals(CONTENT_HEIGHT_PX, assertIs<SnapshotResult.Ready>(result).bitmap.heightPx)
  }

  private fun TestScope.assertFailsAtTheLimit(unansweredAfter: PageStep, wait: String) {
    val drawing = backgroundScope.async {
      SnapshotDrawing(FakePage(unansweredAfter), requestAt(LATER_PART_OFFSET_PX)).draw()
    }

    advanceTimeBy(SNAPSHOT_STEP_TIMEOUT)
    assertFalse(drawing.isCompleted, "The $wait wait ended before its limit")
    runCurrent()

    assertTrue(drawing.isCompleted, "The $wait wait didn't end at its limit")
    assertEquals(SnapshotResult.Failed("Timed out waiting for $wait visual state"), drawing.getCompleted())
  }

  private fun requestAt(offsetYPx: Int) = SnapshotRequest(
    page = WebPage("<html></html>", AllowedWebImages.Empty),
    environment = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = 0),
      fontSizeCssPx = 16f,
      density = 1f,
      widthPx = 10,
      loadImages = false,
    ),
    offsetYPx = offsetYPx,
  )
}

private enum class PageStep { Loaded, LaidOut, Scrolled, Drawn }

private open class FakePage(
  private val unansweredAfter: PageStep? = null,
  private val extent: PageRead = PageRead.Value("$CONTENT_HEIGHT_PX"),
) : DrawablePage {
  private var step = PageStep.Loaded

  override fun requestVisualState(onReached: () -> Unit) {
    if (step != unansweredAfter) onReached()
  }

  override suspend fun readExtent(): PageRead = extent

  override fun layOut(heightPx: Int) {
    step = PageStep.LaidOut
  }

  override fun scrollTo(offsetYPx: Int) {
    step = PageStep.Scrolled
  }

  override fun draw(heightPx: Int): ImageBitmap {
    step = PageStep.Drawn
    return ImageBitmap(10, heightPx)
  }

  override suspend fun readTargets(): SnapshotTargets = SnapshotTargets()
}
