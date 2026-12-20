package dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles

import android.webkit.WebView
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.snapshots.AndroidSnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotConstants
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotDocument
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.awaitVisualState
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import dev.marzahn.gloriana.ui.rendering.web.withLiveWebViewEnvironment
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.ceil
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration

private const val BAND_3_HEIGHT_PX = 1_200f
private const val TEST_WIDTH_PX = 720
private const val TEST_FONT_SIZE_CSS_PX = 16f
private const val MIN_EXPECTED_TILES = 3
private const val MIN_OPAQUE_ALPHA = 200
private const val STRONG_CHANNEL_DELTA = 80
private const val MODERATE_CHANNEL_DELTA = 40
private const val LINK_COLOR_ARGB = 0xFF1A73E8.toInt()
private const val TEXT_COLOR_ARGB = 0xFF111111.toInt()
private const val POST_DRAW_SCROLLED_CALL = 2

@RunWith(AndroidJUnit4::class)
class AndroidTiledSnapshotDeviceTest {
  @Test
  fun tallFixtureCapturesDistinctPixelBandsPerTile() = runBlocking {
    val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(tallBandedMarkup(density)))
    val environment = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = LINK_COLOR_ARGB),
      fontSizeCssPx = TEST_FONT_SIZE_CSS_PX,
      density = density,
      widthPx = TEST_WIDTH_PX,
      loadImages = false,
    )
    val page = WebDocument.build(rendered.tree, SnapshotDocument.baseStylesheet(environment, TEXT_COLOR_ARGB))

    withLiveWebViewEnvironment { env ->
      val snapshotRenderer = AndroidSnapshotRenderer(env.pool)
      val first = assertIs<SnapshotResult.Ready>(
        snapshotRenderer.render(SnapshotRequest(page = page, environment = environment)),
      ).bitmap

      assertTrue(first.contentHeightPx > SnapshotConstants.MAX_SNAPSHOT_HEIGHT_PX)
      assertEquals(SnapshotConstants.MAX_TILE_HEIGHT_PX, first.heightPx)
      assertDominantChannel(first.image.asAndroidBitmap(), expected = ColorChannel.RED)

      val slices = TileLayout.slicesFor(first.contentHeightPx)
      assertTrue(slices.size >= MIN_EXPECTED_TILES)

      val second = renderSlice(snapshotRenderer, page, environment, slices[1])
      assertEquals(slices[1].heightPx, second.heightPx)
      assertDominantChannel(second.image.asAndroidBitmap(), expected = ColorChannel.GREEN)

      val third = renderSlice(snapshotRenderer, page, environment, slices[2])
      assertEquals(slices[2].heightPx, third.heightPx)
      assertDominantChannel(third.image.asAndroidBitmap(), expected = ColorChannel.BLUE)

      val pastEnd = snapshotRenderer.render(
        SnapshotRequest(
          page = page,
          environment = environment,
          offsetYPx = first.contentHeightPx,
        ),
      )
      assertIs<SnapshotResult.Failed>(pastEnd)
    }
  }

  @Test
  fun visualStateTimeoutReturnsFailed() = runBlocking {
    val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(tallBandedMarkup(density)))
    val environment = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = LINK_COLOR_ARGB),
      fontSizeCssPx = TEST_FONT_SIZE_CSS_PX,
      density = density,
      widthPx = TEST_WIDTH_PX,
      loadImages = false,
    )
    val page = WebDocument.build(rendered.tree, SnapshotDocument.baseStylesheet(environment, TEXT_COLOR_ARGB))
    val offsetRequest = SnapshotRequest(
      page = page,
      environment = environment,
      maxHeightPx = SnapshotConstants.MAX_TILE_HEIGHT_PX,
      offsetYPx = SnapshotConstants.MAX_TILE_HEIGHT_PX,
    )

    withLiveWebViewEnvironment { env ->
      assertTimeoutFails(env.pool, offsetRequest) { _, _ -> true }
      assertTimeoutFails(env.pool, offsetRequest) { view, _ -> view.height > 1 && view.scrollY == 0 }
      assertTimeoutFails(env.pool, offsetRequest) { view, _ -> view.scrollY > 0 }
      var scrolledCalls = 0
      assertTimeoutFails(env.pool, offsetRequest) { view, _ ->
        view.scrollY > 0 && ++scrolledCalls == POST_DRAW_SCROLLED_CALL
      }
    }
  }

  private suspend fun assertTimeoutFails(
    pool: WebRendererPool<AndroidWebRenderer>,
    request: SnapshotRequest,
    shouldTimeOut: (WebView, Duration) -> Boolean,
  ) {
    var timedOut = false
    val renderer = AndroidSnapshotRenderer(pool) { view, timeout ->
      if (shouldTimeOut(view, timeout)) {
        timedOut = true
        false
      } else {
        view.awaitVisualState(timeout)
      }
    }
    assertIs<SnapshotResult.Failed>(renderer.render(request))
    assertTrue(timedOut)
  }

  private suspend fun renderSlice(
    renderer: AndroidSnapshotRenderer,
    page: dev.marzahn.gloriana.ui.rendering.web.document.WebPage,
    environment: SnapshotEnvironment,
    slice: TileSlice,
  ) = assertIs<SnapshotResult.Ready>(
    renderer.render(
      SnapshotRequest(
        page = page,
        environment = environment,
        maxHeightPx = slice.heightPx,
        offsetYPx = slice.offsetYPx,
      ),
    ),
  ).bitmap

  private fun tallBandedMarkup(density: Float): String {
    val band1CssPx = ceil(SnapshotConstants.MAX_TILE_HEIGHT_PX / density).toInt()
    val band2CssPx = ceil(SnapshotConstants.MAX_TILE_HEIGHT_PX / density).toInt()
    val band3CssPx = ceil(BAND_3_HEIGHT_PX / density).toInt()
    return buildString {
      append("<style>body{margin:0;padding:0;}")
      append(".b1{height:").append(band1CssPx).append("px;background:#D93025;}")
      append(".b2{height:").append(band2CssPx).append("px;background:#1E8E3E;}")
      append(".b3{height:").append(band3CssPx).append("px;background:#1A73E8;}</style>")
      append("<div class=\"b1\">Band 1</div>")
      append("<div class=\"b2\">Band 2</div>")
      append("<div class=\"b3\">Band 3</div>")
    }
  }

  private enum class ColorChannel { RED, GREEN, BLUE }

  private fun assertDominantChannel(bitmap: android.graphics.Bitmap, expected: ColorChannel) {
    val pixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
    val r = android.graphics.Color.red(pixel)
    val g = android.graphics.Color.green(pixel)
    val b = android.graphics.Color.blue(pixel)
    val a = android.graphics.Color.alpha(pixel)
    assertTrue(a > MIN_OPAQUE_ALPHA, "Expected opaque pixel, got argb=($a,$r,$g,$b)")
    when (expected) {
      ColorChannel.RED -> assertTrue(
        r > g + STRONG_CHANNEL_DELTA && r > b + STRONG_CHANNEL_DELTA,
        "Expected red, got rgb=($r,$g,$b)",
      )
      ColorChannel.GREEN -> assertTrue(
        g > r + MODERATE_CHANNEL_DELTA && g > b + MODERATE_CHANNEL_DELTA,
        "Expected green, got rgb=($r,$g,$b)",
      )
      ColorChannel.BLUE -> assertTrue(
        b > r + STRONG_CHANNEL_DELTA && b > g + MODERATE_CHANNEL_DELTA,
        "Expected blue, got rgb=($r,$g,$b)",
      )
    }
  }
}
