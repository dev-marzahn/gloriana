package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotDocument
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotKey
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotVariant
import dev.marzahn.gloriana.ui.rendering.web.snapshots.VariantSnapshots
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TileLayout
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import java.util.Base64
import java.util.concurrent.CompletableFuture
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val TEST_WIDTH_PX = 8
private const val OPAQUE = 0xFF shl 24

class DesktopSnapshotRendererTest {
  @Test
  fun `asked for the second part of a page, desktop returns the second part`() = runTest {
    val part = StripedPage(heightCss = 5_000).draws(offsetYPx = 2_048, maxHeightPx = 2_048)

    assertEquals(2_048, part.offsetYPx)
    assertContentEquals((2_048 until 4_096).toList(), part.pageRows())
  }

  @Test
  fun `the parts of a page join without a gap or a repeated row at every density`() = runTest {
    for (density in listOf(0.8f, 1f, 1.1f, 1.25f, 4f / 3f, 1.5f, 1.75f, 2f)) {
      val page = StripedPage(heightCss = 6_001, density)
      val first = page.draws()
      val slices = TileLayout.slicesFor(first.content.px)
      val parts = listOf(first) + slices.drop(1).map { page.draws(it.offsetYPx, it.heightPx) }

      assertEquals(slices.map { it.heightPx }, parts.map { it.heightPx }, "density $density")
      assertContentEquals((0 until first.content.px).toList(), parts.flatMap { it.pageRows() }, "density $density")
    }
  }

  @Test
  fun `a page of 4096 px is one picture`() = runTest {
    val whole = StripedPage(heightCss = 4_096).draws()

    assertEquals(4_096, whole.content.px)
    assertContentEquals((0 until 4_096).toList(), whole.pageRows())
  }

  @Test
  fun `a link and a section header in the short last part are hit where they are drawn`() = runTest {
    val page = StripedPage(
      heightCss = 3_000,
      density = 1.5f,
      targets = listOf(
        PageTarget("https://example.org/earlier", topCss = 2_600),
        PageTarget("https://example.org/last", topCss = 2_800),
        PageTarget("closed:2:notes", topCss = 2_900),
      ),
    )
    val last = page.draws(offsetYPx = 4_096, maxHeightPx = 404).targets

    assertEquals(listOf("https://example.org/last"), last.links.map { it.url })
    assertEquals("https://example.org/last", last.linkAt(4f, 2_805 * 1.5f - 4_096))
    assertNull(last.linkAt(4f, 2_795 * 1.5f - 4_096))
    assertEquals("notes", last.summaryAt(Offset(4f, 2_905 * 1.5f - 4_096))?.id)
  }

  @Test
  fun `a part drawn once is taken from the cache, the first part included`() = runTest {
    val page = StripedPage(heightCss = 5_000)
    val snapshots = VariantSnapshots(page.environment, page.renderer(), SnapshotCache(maxBytes = 1_024L * 1_024L))
    val message = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone("Harbour timetable"))
    val key = SnapshotKey("hash", OPAQUE)
    val variant =
      SnapshotVariant(key, emptyMap(), message.tree, SnapshotDocument.headStyle(page.environment, key.textColorArgb))
    val first = assertIs<SnapshotResult.Ready>(snapshots.wholePage(variant)).bitmap
    val slices = TileLayout.slicesFor(first.content.px)

    assertSame(first, snapshots.cachedTile(variant, slices.first()))
    for (slice in slices.drop(1)) {
      assertSame(assertNotNull(snapshots.renderTile(variant, slice)), snapshots.cachedTile(variant, slice))
    }
  }

  @Test
  fun `a part that starts at or past the end of the page has failed`() = runTest {
    val page = StripedPage(heightCss = 5_000)

    for (offset in listOf(5_000, 6_144)) {
      assertIs<SnapshotResult.Failed>(page.renderer().render(page.request(offset)))
    }
  }

  @Test
  fun `a picture whose links can't be read has failed`() = runTest {
    val page = StripedPage(heightCss = 120)
    val result = page.renderer(mapOf("Runtime.evaluate" to "{}")).render(page.request())

    assertIs<SnapshotResult.Failed>(result)
  }

  @Test
  fun `a page that gives no picture has failed`() = runTest {
    val page = StripedPage(heightCss = 120)
    val result = page.renderer(mapOf("Page.captureScreenshot" to "{}")).render(page.request())

    assertIs<SnapshotResult.Failed>(result)
  }

  @Test
  fun `a picture with fewer rows than the part has failed`() = runTest {
    val page = StripedPage(heightCss = 120)
    val cutShort = page.answer("Page.captureScreenshot", """{"clip":{"y":0,"height":100}}""")
    val result = page.renderer(mapOf("Page.captureScreenshot" to cutShort)).render(page.request())

    assertIs<SnapshotResult.Failed>(result)
  }

  @Test
  fun renderReturnsReadyAndDestroysRendererWhenResetClearOverrideFails() = runTest {
    val page = StripedPage(heightCss = 120)
    val loadSignals = DesktopLoadSignals()
    var browserClosed = false
    var clientDisposed = false
    val renderer = fakeDesktopWebRenderer(
      loadSignals = loadSignals,
      browser = fakeCefBrowser(onLoadUrl = loadSignals::onLoadEnd, onClose = { browserClosed = true }),
      onDisposeClient = { clientDisposed = true },
    ) { method, params ->
      if (method == "Emulation.clearDeviceMetricsOverride") {
        CompletableFuture.failedFuture(IllegalStateException("clear override failed"))
      } else {
        CompletableFuture.completedFuture(page.answer(method, params))
      }
    }
    val pool = BoundedWebRendererPool(capacity = 1) { renderer }
    val result = DesktopSnapshotRenderer(pool).render(page.request())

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
    val request = StripedPage(heightCss = 120).request()
    val result = assertIs<SnapshotResult.Failed>(DesktopSnapshotRenderer(pool).render(request))

    assertTrue("IllegalStateException" in result.reason, result.reason)
    assertTrue("metrics boom" in result.reason, result.reason)
  }
}

private class PageTarget(val target: String, val topCss: Int) {
  val bottomCss: Int = topCss + 20
}

private class StripedPage(
  private val heightCss: Int,
  private val density: Float = 1f,
  private val targets: List<PageTarget> = emptyList(),
) {
  private var windowHeightCss = 0

  val environment = SnapshotEnvironment(
    theme = testSnapshotTheme(dark = false, linkColorArgb = OPAQUE),
    fontSizeCssPx = 16f,
    density = density,
    widthPx = TEST_WIDTH_PX,
    loadImages = false,
  )

  fun request(offsetYPx: Int = 0, maxHeightPx: Int = 4_096) = SnapshotRequest(
    page = WebPage("<!DOCTYPE html><html><body>hi</body></html>", AllowedWebImages(emptyMap())),
    environment = environment,
    maxHeightPx = maxHeightPx,
    offsetYPx = offsetYPx,
  )

  fun renderer(answers: Map<String, String> = emptyMap()): DesktopSnapshotRenderer {
    val loadSignals = DesktopLoadSignals()
    val renderer = fakeDesktopWebRenderer(
      loadSignals = loadSignals,
      browser = fakeCefBrowser(onLoadUrl = loadSignals::onLoadEnd),
    ) { method, params -> CompletableFuture.completedFuture(answers[method] ?: answer(method, params)) }
    return DesktopSnapshotRenderer(BoundedWebRendererPool(capacity = 1) { renderer })
  }

  suspend fun draws(offsetYPx: Int = 0, maxHeightPx: Int = 4_096): SnapshotBitmap =
    assertIs<SnapshotResult.Ready>(renderer().render(request(offsetYPx, maxHeightPx))).bitmap

  fun answer(method: String, params: String?): String {
    val asked = params?.let { Json.parseToJsonElement(it).jsonObject } ?: JsonObject(emptyMap())
    return when (method) {
      "Page.getLayoutMetrics" -> """{"cssContentSize":{"width":8,"height":$heightCss}}"""
      "Emulation.setDeviceMetricsOverride" -> "{}".also { windowHeightCss = asked.number("height").toInt() }
      "Page.captureScreenshot" -> screenshot(asked.getValue("clip").jsonObject)
      "Runtime.evaluate" -> evaluated(asked.getValue("expression").jsonPrimitive.content)
      else -> "{}"
    }
  }

  private fun screenshot(clip: JsonObject): String {
    val firstRow = (clip.number("y") * density).roundToInt()
    val rows = ImageBitmap(TEST_WIDTH_PX, (clip.number("height") * density).roundToInt()).asSkiaBitmap()
    for (y in 0 until rows.height) {
      rows.erase(OPAQUE or (firstRow + y), IRect.makeXYWH(0, y, TEST_WIDTH_PX, 1))
    }
    val png = checkNotNull(Image.makeFromBitmap(rows).encodeToData(EncodedImageFormat.PNG)).bytes
    return """{"data":"${Base64.getEncoder().encodeToString(png)}"}"""
  }

  private fun evaluated(expression: String): String {
    val scrolledTo = Regex("""scrollTo\(\{top:([\d.]+)""").find(expression)?.groupValues?.get(1)?.toDouble()
    val value = if (scrolledTo == null) "ok" else readFrom(scrolledTo)
    return buildJsonObject { putJsonObject("result") { put("value", value) } }.toString()
  }

  private fun readFrom(scrolledTo: Double): String {
    val windowTop = floor(scrolledTo).toInt().coerceAtMost((heightCss - windowHeightCss).coerceAtLeast(0))
    val inWindow = targets.filter { it.bottomCss > windowTop && it.topCss < windowTop + windowHeightCss }
    val lines = inWindow.map {
      listOf(0, it.topCss - windowTop, 8, it.bottomCss - windowTop, it.target).joinToString("\t")
    }
    return (listOf("$windowTop") + lines).joinToString("\n")
  }
}

private fun JsonObject.number(name: String): Double = getValue(name).jsonPrimitive.double

private fun SnapshotBitmap.pageRows(): List<Int> {
  val pixels = IntArray(widthPx * heightPx)
  image.readPixels(pixels)
  return List(heightPx) { pixels[it * widthPx] and 0xFFFFFF }
}
