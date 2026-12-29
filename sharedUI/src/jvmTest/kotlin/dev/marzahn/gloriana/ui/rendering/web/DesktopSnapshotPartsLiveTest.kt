package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.logic.testing.HeavyE2e
import dev.marzahn.gloriana.logic.testing.JCEF_LIVE_TAG
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TileLayout
import dev.marzahn.gloriana.ui.testing.onWorkerThread
import dev.marzahn.gloriana.ui.testing.solidPngBytes
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.TestInstance
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val WIDTH_PX = 300
private const val IMAGE_SIDE_PX = 64
private val IMAGE_COLOR = Color.Green

@HeavyE2e
@Tag(JCEF_LIVE_TAG)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DesktopSnapshotPartsLiveTest {
  private val scriptsAllowed = object : JavaScriptGate {
    override suspend fun evaluate() = JavaScriptGateDecision(JavaScriptGateStatus.Allowed)
  }
  private val imagePng = solidPngBytes(IMAGE_SIDE_PX, IMAGE_COLOR.toArgb())
  private val pool = BoundedWebRendererPool(capacity = 1) {
    onWorkerThread {
      createDesktopWebRenderer(
        fetchImage = { _, _ -> ImageFetchResult.Loaded(imagePng, "image/png") },
        gate = scriptsAllowed,
      )
    }
  }

  @AfterAll
  fun closePool() = runBlocking { pool.close() }

  @Test
  fun `each part of a tall page is drawn with the links pictured in it`(): Unit = runBlocking {
    val density = 1.5f
    val bandHeightCss = 100
    val bands = 40
    val bandAfterStickyLink = 30
    val stickyLink = "https://example.org/sticky"
    val fixedLink = "https://example.org/fixed"
    val html = "<style>html,body{margin:0;padding:0}a{display:block;height:40px}" +
      ".sticky{position:sticky;bottom:0;margin-bottom:-40px;background:#f00}" +
      ".fixed{position:fixed;top:1500px;left:0;right:0;background:#0f0}" +
      ".overlay{position:fixed;inset:0 0 0 50%;z-index:9;opacity:.99}</style>" +
      (0 until bands).joinToString("") { band ->
        (if (band == bandAfterStickyLink) """<a href="$stickyLink" class="sticky"></a>""" else "") +
          """<div style="height:${bandHeightCss}px;background:rgb($band,0,86)">""" +
          """<a href="https://example.org/$band" style="background:rgb($band,255,86)"></a></div>"""
      } + """<a href="$fixedLink" class="fixed"></a><div class="overlay"></div>"""
    val slices = TileLayout.slicesFor((bands * bandHeightCss * density).toInt())
    val overlayBottomPx = cssPxCovering(slices.first().heightPx, density) * density
    val besideOverlayPx = WIDTH_PX * 0.25f
    val underOverlayPx = WIDTH_PX * 0.75f

    fun linkPicturedAs(color: Color, rowOnPage: Int): String? {
      val band = (rowOnPage / (bandHeightCss * density)).toInt()
      return when (color) {
        Color.Red -> stickyLink
        Color.Green -> fixedLink
        Color(band, 255, 86) -> "https://example.org/$band"
        else -> null.also { assertEquals(Color(band, 0, 86), color, "row $rowOnPage of the page") }
      }
    }

    val picturedAfterFirstPart = mutableSetOf<String?>()
    for (slice in slices) {
      val part = drawPart(html, density, slice.offsetYPx, slice.heightPx, javaScriptRequested = false)
      val pixels = IntArray(part.widthPx * part.heightPx)
      part.image.readPixels(pixels)

      assertEquals(slice.heightPx, part.heightPx)
      for (y in 0 until part.heightPx) {
        val row = "row $y of part ${slice.index}"
        val rowOnPage = slice.offsetYPx + y
        val pictured = linkPicturedAs(Color(pixels[y * part.widthPx]), rowOnPage)
        val reachable = pictured.takeUnless { rowOnPage < overlayBottomPx }
        assertEquals(pictured, part.targets.linkAt(besideOverlayPx, y + 0.5f), "$row, beside the overlay")
        assertEquals(reachable, part.targets.linkAt(underOverlayPx, y + 0.5f), "$row, on the overlay's side")
        if (slice.index > 0) picturedAfterFirstPart += pictured
      }
    }
    assertContains(picturedAfterFirstPart, stickyLink)
    assertContains(picturedAfterFirstPart, fixedLink)
  }

  @Test
  fun `a lazy image in a later part is drawn when scripts may run`(): Unit = runBlocking {
    val imageTopPx = 5_500
    val partTopPx = 4_096
    val html = "<style>html,body{margin:0;padding:0}img{display:block}</style>" +
      """<div style="height:${imageTopPx}px"></div>""" +
      """<img loading="lazy" src="https://example.com/a.png" width="$IMAGE_SIDE_PX" height="$IMAGE_SIDE_PX">""" +
      """<div style="height:500px"></div>"""

    val part = drawPart(html, density = 1f, partTopPx, maxHeightPx = 1_900, javaScriptRequested = true)

    val imageMiddle = IMAGE_SIDE_PX / 2
    assertEquals(
      IMAGE_COLOR.toArgb(),
      part.image.asSkiaBitmap().getColor(imageMiddle, imageTopPx - partTopPx + imageMiddle),
    )
  }

  private suspend fun drawPart(
    html: String,
    density: Float,
    offsetYPx: Int,
    maxHeightPx: Int,
    javaScriptRequested: Boolean,
  ): SnapshotBitmap {
    val tree = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html)).tree
    val request = SnapshotRequest(
      page = WebDocument.build(tree, javaScriptRequested = javaScriptRequested),
      environment = SnapshotEnvironment(
        theme = testSnapshotTheme(dark = false, linkColorArgb = Color.Blue.toArgb()),
        fontSizeCssPx = 16f,
        density = density,
        widthPx = WIDTH_PX,
        loadImages = true,
      ),
      javaScriptRequested = javaScriptRequested,
      maxHeightPx = maxHeightPx,
      offsetYPx = offsetYPx,
    )
    return assertIs<SnapshotResult.Ready>(DesktopSnapshotRenderer(pool).render(request)).bitmap
  }
}
