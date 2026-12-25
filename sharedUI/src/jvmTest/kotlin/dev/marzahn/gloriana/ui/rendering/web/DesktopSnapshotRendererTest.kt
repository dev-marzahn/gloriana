package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.ContentHeight
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotLinkRects
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import kotlinx.coroutines.test.runTest
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration

private const val TEST_WIDTH_PX = 320
private const val TEST_HEIGHT_PX = 120
private const val ONE_BY_ONE_PNG_BASE64 =
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="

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
        evaluateString = { _, _ -> listOf(0, 0, 100, 40, "https://example.org/").joinToString("\t") },
      ),
    )

    assertEquals(listOf("https://example.org/"), result.bitmap.targets.links.map { it.url })
  }

  @Test
  fun renderReturnsReadyAndDestroysRendererWhenResetClearOverrideFails() = runTest {
    val loadSignals = DesktopLoadSignals()
    var browserClosed = false
    var clientDisposed = false
    val renderer = fakeDesktopWebRenderer(
      loadSignals = loadSignals,
      browser = fakeCefBrowser(onLoadUrl = loadSignals::onLoadEnd, onClose = { browserClosed = true }),
      onDisposeClient = { clientDisposed = true },
    ) { method, _ ->
      when (method) {
        "Page.getLayoutMetrics" ->
          CompletableFuture.completedFuture("""{"cssContentSize":{"width":100,"height":120}}""")
        "Runtime.evaluate" -> CompletableFuture.completedFuture("""{"result":{"value":"ok"}}""")
        "Page.captureScreenshot" -> CompletableFuture.completedFuture("""{"data":"$ONE_BY_ONE_PNG_BASE64"}""")
        "Emulation.clearDeviceMetricsOverride" ->
          CompletableFuture.failedFuture(IllegalStateException("clear override failed"))
        else -> CompletableFuture.completedFuture("{}")
      }
    }
    val pool = BoundedWebRendererPool(capacity = 1) { renderer }
    val result = DesktopSnapshotRenderer(pool).render(testSnapshotRequest())

    val ready = assertIs<SnapshotResult.Ready>(result)
    assertEquals(120, ready.bitmap.content.px)
    assertTrue(browserClosed)
    assertTrue(clientDisposed)
  }

  @Test
  fun renderReturnsFailedWithExceptionReasonWhenDevToolsFails() = runTest {
    val loadSignals = DesktopLoadSignals()
    val renderer = fakeDesktopWebRenderer(
      loadSignals = loadSignals,
      browser = fakeCefBrowser(onLoadUrl = loadSignals::onLoadEnd),
    ) { method, _ ->
      if (method == "Page.getLayoutMetrics") {
        CompletableFuture.failedFuture(IllegalStateException("metrics boom"))
      } else {
        CompletableFuture.completedFuture("{}")
      }
    }
    val pool = BoundedWebRendererPool(capacity = 1) { renderer }
    val result = assertIs<SnapshotResult.Failed>(DesktopSnapshotRenderer(pool).render(testSnapshotRequest()))

    assertTrue("IllegalStateException" in result.reason, result.reason)
    assertTrue("metrics boom" in result.reason, result.reason)
  }

  private fun testSnapshotRequest(): SnapshotRequest = SnapshotRequest(
    page = WebPage(
      html = "<!DOCTYPE html><html><body>hi</body></html>",
      remoteImages = AllowedWebImages(emptyMap()),
    ),
    environment = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF000000.toInt()),
      fontSizeCssPx = 16f,
      density = 1f,
      widthPx = TEST_WIDTH_PX,
      loadImages = false,
    ),
  )

  private fun paintedFrame(): PaintedFrame = PaintedFrame(
    bitmap = ImageBitmap(TEST_WIDTH_PX, TEST_HEIGHT_PX),
    widthPx = TEST_WIDTH_PX,
    heightPx = TEST_HEIGHT_PX,
  )
}
