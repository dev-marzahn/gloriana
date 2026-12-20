package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.ContentHeight
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotLinkRects
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.time.Duration

private const val TEST_WIDTH_PX = 320
private const val TEST_HEIGHT_PX = 120

class DesktopSnapshotRendererTest {
  @Test
  fun nullLinkReadReturnsFailed() = runTest {
    var observedTimeout: Duration? = null
    val result = captureAndReadLinks(
      contentHeight = ContentHeight(px = TEST_HEIGHT_PX, measured = true),
      density = 1f,
      capture = { paintedFrame() },
      evaluateString = { _, timeout ->
        observedTimeout = timeout
        null
      },
    )

    assertIs<SnapshotResult.Failed>(result)
    assertEquals(SnapshotLinkRects.LINK_EVAL_TIMEOUT, observedTimeout)
  }

  @Test
  fun nullPaintReturnsFailedWithoutEvaluatingLinks() = runTest {
    var evaluated = false
    val result = captureAndReadLinks(
      contentHeight = ContentHeight(px = TEST_HEIGHT_PX, measured = true),
      density = 1f,
      capture = { null },
      evaluateString = { _, _ ->
        evaluated = true
        ""
      },
    )

    assertIs<SnapshotResult.Failed>(result)
    assertFalse(evaluated)
  }

  @Test
  fun parsedLinkReadReturnsReadyWithLinks() = runTest {
    val result = assertIs<SnapshotResult.Ready>(
      captureAndReadLinks(
        contentHeight = ContentHeight(px = TEST_HEIGHT_PX, measured = true),
        density = 1f,
        capture = { paintedFrame() },
        evaluateString = { _, _ -> "0\t0\t100\t40\thttps://example.org/" },
      ),
    )

    assertEquals(listOf("https://example.org/"), result.bitmap.links.map { it.url })
  }

  private fun paintedFrame(): PaintedFrame = PaintedFrame(
    bitmap = ImageBitmap(TEST_WIDTH_PX, TEST_HEIGHT_PX),
    widthPx = TEST_WIDTH_PX,
    heightPx = TEST_HEIGHT_PX,
  )
}
