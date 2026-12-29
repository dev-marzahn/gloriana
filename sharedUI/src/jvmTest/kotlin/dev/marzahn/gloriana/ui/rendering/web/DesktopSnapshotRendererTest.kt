package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptLimits
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import dev.marzahn.gloriana.logic.template.engine.scriptEngineModule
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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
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
import org.koin.dsl.koinApplication
import java.util.Base64
import java.util.concurrent.CompletableFuture
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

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
        PageTarget("notes", topCss = 2_900, sectionHeader = true),
      ),
    )
    val last = page.draws(offsetYPx = 4_096, maxHeightPx = 404).targets

    assertEquals(listOf("https://example.org/last"), last.links.map { it.url })
    assertEquals("https://example.org/last", last.linkAt(4f, 2_805 * 1.5f - 4_096))
    assertNull(last.linkAt(4f, 2_795 * 1.5f - 4_096))
    assertEquals("notes", last.summaryAt(Offset(4f, 2_905 * 1.5f - 4_096))?.id)
  }

  @Test
  fun `a fixed link pictured in a later part is hit there, and the link it covers is not`() = runTest {
    val page = StripedPage(
      heightCss = 5_000,
      targets = listOf(
        PageTarget("https://example.org/covered", topCss = 2_100),
        PageTarget("https://example.org/below", topCss = 2_200),
        PageTarget("https://example.org/fixed", topCss = 2_090, heightCss = 50, Placement.Fixed()),
      ),
    )
    val second = page.draws(offsetYPx = 2_048, maxHeightPx = 2_048).targets
    val last = page.draws(offsetYPx = 4_096, maxHeightPx = 904).targets

    assertEquals("https://example.org/fixed", second.linkAt(4f, 2_091f - 2_048))
    assertEquals("https://example.org/fixed", second.linkAt(4f, 2_110f - 2_048))
    assertEquals("https://example.org/below", second.linkAt(4f, 2_210f - 2_048))
    assertEquals(emptyList(), last.links.map { it.url })
  }

  @Test
  fun `a fixed link inside a fixed box is hit where a later part pictures it`() = runTest {
    val page = StripedPage(
      heightCss = 5_000,
      targets = listOf(
        PageTarget("box", topCss = 2_090, heightCss = 50, Placement.Fixed(leftCss = 4, widthCss = 4)),
        PageTarget(
          "https://example.org/nested",
          topCss = 2_100,
          placement = Placement.Fixed(leftCss = 0, widthCss = 4, inside = "box"),
        ),
      ),
    )
    val second = page.draws(offsetYPx = 2_048, maxHeightPx = 2_048).targets

    assertEquals("https://example.org/nested", second.linkAt(2f, 2_110f - 2_048))
    assertNull(second.linkAt(6f, 2_110f - 2_048))
  }

  @Test
  fun `a fixed link with its own scale is hit where a later part pictures it`() = runTest {
    val page = StripedPage(
      heightCss = 5_000,
      targets = listOf(
        PageTarget("https://example.org/scaled", topCss = 2_100, heightCss = 40, Placement.Fixed(scale = 0.5)),
      ),
    )
    val second = page.draws(offsetYPx = 2_048, maxHeightPx = 2_048).targets

    assertEquals("https://example.org/scaled", second.linkAt(4f, 2_111f - 2_048))
    assertEquals("https://example.org/scaled", second.linkAt(4f, 2_129f - 2_048))
    assertNull(second.linkAt(4f, 2_109f - 2_048))
    assertNull(second.linkAt(4f, 2_131f - 2_048))
  }

  @Test
  fun `a full-height link with no height in a fixed box stays out of the way in a later part`() = runTest {
    val page = StripedPage(
      heightCss = 5_000,
      targets = listOf(
        PageTarget("https://example.org/below-box", topCss = 2_140),
        PageTarget("box", topCss = 2_090, heightCss = 40, Placement.Fixed()),
        PageTarget("https://example.org/empty", topCss = 40, placement = Placement.FullHeightOf("box")),
      ),
    )
    val second = page.draws(offsetYPx = 2_048, maxHeightPx = 2_048).targets

    assertEquals("https://example.org/below-box", second.linkAt(4f, 2_150f - 2_048))
    assertEquals(listOf("https://example.org/below-box"), second.links.map { it.url })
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
  fun `a page is drawn when the browser loses its first three answers to every question`() = runTest {
    val page = StripedPage(heightCss = 120)
    val loadSignals = DesktopLoadSignals()
    val timesAsked = mutableMapOf<Pair<String, String?>, Int>()
    val renderer = fakeDesktopWebRenderer(
      loadSignals = loadSignals,
      browser = fakeCefBrowser(onLoadUrl = loadSignals::onLoadEnd),
    ) { method, params ->
      val asked = timesAsked.merge(method to params, 1, Int::plus) ?: 1
      if (asked <= 3) CompletableFuture() else CompletableFuture.completedFuture(page.answer(method, params))
    }
    val pool = BoundedWebRendererPool(capacity = 1) { renderer }
    val result = DesktopSnapshotRenderer(pool, StandardTestDispatcher(testScheduler)).render(page.request())

    assertContentEquals((0 until 120).toList(), assertIs<SnapshotResult.Ready>(result, "$result").bitmap.pageRows())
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

private val PageScriptLimits = ScriptLimits(perCall = 5.seconds, perTask = 5.seconds, memoryBytes = 8L * 1024 * 1024)

private class PageTarget(
  private val name: String,
  private val topCss: Int,
  private val heightCss: Int = 20,
  private val placement: Placement = Placement.InFlow,
  private val sectionHeader: Boolean = false,
) {
  fun script(): String =
    "{ name: '$name', top: $topCss, height: $heightCss, sectionHeader: $sectionHeader, ${placement.script()} }"
}

private sealed interface Placement {
  fun script(): String

  data object InFlow : Placement {
    override fun script(): String = "fixed: null, inside: null, fullHeight: false"
  }

  class Fixed(
    private val leftCss: Int = 0,
    private val widthCss: Int = TEST_WIDTH_PX,
    private val scale: Double = 1.0,
    private val inside: String? = null,
  ) : Placement {
    override fun script(): String =
      "fixed: { left: $leftCss, width: $widthCss, scale: $scale }, " +
        "inside: ${inside?.let { "'$it'" }}, fullHeight: false"
  }

  class FullHeightOf(private val box: String) : Placement {
    override fun script(): String = "fixed: null, inside: '$box', fullHeight: true"
  }
}

private fun pageScript(targets: List<PageTarget>, heightCss: Int, windowHeightCss: Int): String = """
  globalThis.window = globalThis;
  globalThis.innerWidth = $TEST_WIDTH_PX;
  globalThis.innerHeight = $windowHeightCss;
  globalThis.scrollY = 0;
  globalThis.scrollTo = ({ top }) => {
    scrollY = Math.floor(Math.min(top, Math.max(0, $heightCss - innerHeight)));
  };
  globalThis.getComputedStyle = (element) => ({
    position: element.fixed ? 'fixed' : 'static',
    transform: 'none',
    opacity: '1',
    visibility: 'visible',
    ...(element.fixed && { ...element.usedInsets(), ...element.margins() }),
  });
  ${pageElementsScript(targets)}
  const contains = (rect, x, y) => rect.left <= x && x < rect.right && rect.top <= y && y < rect.bottom;
  globalThis.document = {
    images: [],
    querySelectorAll: () => elements,
    elementFromPoint: (x, y) => elements.slice().reverse()
      .find((element) => element.getClientRects().some((rect) => contains(rect, x, y))),
  };
"""

private fun pageElementsScript(targets: List<PageTarget>): String = """
  const rectOf = (left, top, width, height) => ({ left, top, width, height, right: left + width, bottom: top + height });
  const targets = [${targets.joinToString { it.script() }}];
  const elements = targets.map(({ name, top, height, fixed, inside, fullHeight, sectionHeader }) => ({
    fixed,
    tagName: sectionHeader ? 'SUMMARY' : 'A',
    href: name,
    get parentElement() {
      if (sectionHeader) return { open: false, parentElement: null, getAttribute: () => name };
      return elements.find((element) => element.href === inside) ?? null;
    },
    style: {
      display: 'block',
      transform: '',
      setProperty(property, value) { this[property] = value; },
    },
    containingRect() {
      let ancestor = this.parentElement;
      while (ancestor && !ancestor.style.transform) ancestor = ancestor.parentElement;
      return ancestor?.getBoundingClientRect() ?? rectOf(0, 0, innerWidth, innerHeight);
    },
    margins() {
      return { marginTop: this.style['margin-top'] ?? '0px', marginBottom: this.style['margin-bottom'] ?? '0px' };
    },
    marginHeight() { return parseFloat(this.margins().marginTop) + parseFloat(this.margins().marginBottom); },
    usedInsets() {
      const usedTop = parseFloat(this.style.top ?? top);
      const autoBottom = this.containingRect().height - usedTop - this.marginHeight() - height;
      return { top: usedTop + 'px', bottom: parseFloat(this.style.bottom ?? autoBottom) + 'px' };
    },
    hasDefiniteHeight() { return this.style.bottom !== undefined; },
    getBoundingClientRect() {
      if (fullHeight) {
        const box = this.parentElement.getBoundingClientRect();
        return rectOf(box.left, box.top + top, box.width, this.parentElement.hasDefiniteHeight() ? box.height : 0);
      }
      if (!fixed) return rectOf(0, top - scrollY, innerWidth, height);
      const container = this.containingRect(), insets = this.usedInsets();
      const layoutTop = parseFloat(insets.top) + parseFloat(this.margins().marginTop);
      const layoutHeight =
        container.height - parseFloat(insets.top) - parseFloat(insets.bottom) - this.marginHeight();
      const translated = Number(/translateY\((.*)px\)/.exec(this.style.transform)?.[1] ?? 0);
      const inset = (1 - fixed.scale) / 2;
      return rectOf(
        container.left + fixed.left + fixed.width * inset,
        container.top + layoutTop + layoutHeight * inset + translated * fixed.scale,
        fixed.width * fixed.scale,
        layoutHeight * fixed.scale,
      );
    },
    getClientRects() { return this.style.display === 'none' ? [] : [this.getBoundingClientRect()]; },
    closest() { return this; },
  }));
"""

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
    val result = scriptEngine.open(PageScriptLimits).use { session ->
      runBlocking { session.evaluate(pageScript(targets, heightCss, windowHeightCss) + expression) }
    }
    val value = assertIs<ScriptResult.Value<String>>(result).value
    return buildJsonObject { putJsonObject("result") { put("value", value) } }.toString()
  }

  private companion object {
    val scriptEngine = koinApplication { modules(scriptEngineModule) }.koin.get<ScriptEngine>()
  }
}

private fun JsonObject.number(name: String): Double = getValue(name).jsonPrimitive.double

private fun SnapshotBitmap.pageRows(): List<Int> {
  val pixels = IntArray(widthPx * heightPx)
  image.readPixels(pixels)
  return List(heightPx) { pixels[it * widthPx] and 0xFFFFFF }
}
