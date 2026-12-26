package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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
  fun `a loaded page that never answers fails the picture after 2 seconds`() = runTest {
    assertFailsAtTheLimit(unansweredAfter = PageStep.Loaded, wait = "initial")
  }

  @Test
  fun `a later part that never answers once laid out fails the picture after 2 seconds`() = runTest {
    assertFailsAtTheLimit(unansweredAfter = PageStep.LaidOut, wait = "offset")
  }

  @Test
  fun `a scrolled page that never answers fails the picture after 2 seconds`() = runTest {
    assertFailsAtTheLimit(unansweredAfter = PageStep.Scrolled, wait = "scrolled")
  }

  @Test
  fun `a drawn page that never answers fails the picture after 2 seconds`() = runTest {
    assertFailsAtTheLimit(unansweredAfter = PageStep.Drawn, wait = "drawn")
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

    advanceTimeBy(2.seconds)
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

private class FakePage(private val unansweredAfter: PageStep) : DrawablePage {
  private var step = PageStep.Loaded

  override fun requestVisualState(onReached: () -> Unit) {
    if (step != unansweredAfter) onReached()
  }

  override suspend fun readExtentPx(): Int = CONTENT_HEIGHT_PX

  override fun contentHeightCss(): Int = CONTENT_HEIGHT_PX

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
