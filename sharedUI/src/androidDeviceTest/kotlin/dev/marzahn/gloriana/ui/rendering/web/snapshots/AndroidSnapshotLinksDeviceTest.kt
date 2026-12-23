package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.withLiveWebViewEnvironment
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration

private const val TEST_WIDTH_PX = 720
private const val TEST_FONT_SIZE_CSS_PX = 16f
private const val LINK_COLOR_ARGB = 0xFF1A73E8.toInt()
private const val TEXT_COLOR_ARGB = 0xFF111111.toInt()
private const val EDGE_INSET_PX = 5f

@RunWith(AndroidJUnit4::class)
class AndroidSnapshotLinksDeviceTest {
  @Test
  fun androidSnapshotRendererCollectsLinkRectsWithJavaScriptOff() = runBlocking {
    val targetUrl = "https://tickets.harbour-ferries.example/night/crossing"
    val markup = """<style>.b{display:grid;}</style><div class="b">""" +
      """<a href="$targetUrl" style="display:block;width:200px;height:60px;">Buy ticket</a>""" +
      """<div style="height:120px;">Plain area</div></div>"""
    val bitmap = render(markup)
    val rect = assertNotNull(bitmap.links.firstOrNull { it.url == targetUrl })
    assertEquals(
      targetUrl,
      bitmap.linkAt((rect.leftPx + rect.rightPx) / 2f, (rect.topPx + rect.bottomPx) / 2f),
    )
    assertNull(bitmap.linkAt(bitmap.widthPx - EDGE_INSET_PX, bitmap.heightPx - EDGE_INSET_PX))
  }

  @Test
  fun onlyThePaintedSummaryIsHittableUnderAClippedRowAndOverACoveredRow() = runBlocking {
    fun row(label: String) = "<details data-gloriana-section='$label'><summary>$label</summary></details>"
    val bitmap = render(
      "<style>summary{display:block;height:48px}</style>" +
        "<div style='overflow:hidden;height:0'>${row("Status")}</div>" +
        "<div style='position:absolute;width:100%'>${row("Hidden")}</div>" +
        "<div style='position:relative;background:white'>${row("Notebook")}</div>",
    )
    assertEquals(listOf("Notebook"), bitmap.summaries.map { it.id })
  }

  @Test
  fun aDenseGridReportsTruncationAndKeepsEarlierTargets() = runBlocking {
    val grid = (1..130).joinToString("") {
      "<i style='position:absolute;left:${it}px;top:${it}px;width:1px;height:1px'></i>"
    }
    val bitmap = render(
      "<style>summary{display:block;height:180px;position:relative}</style>" +
        "<a href='https://example.org'>Link</a>" +
        "<details data-gloriana-section='status'><summary>Status$grid</summary></details>",
    )
    assertEquals(true, bitmap.probeLimitReached)
    assertEquals("https://example.org/", bitmap.links.first().url)
  }

  @Test
  fun linkReadTimeoutReturnsFailed(): Unit = runBlocking {
    val onlyTheLinkReadExpires = UNLIMITED_SNAPSHOT_TIMEOUTS.copy(linkEval = Duration.ZERO)
    val result = renderResult("<a href='https://example.org'>Link</a>") { pool ->
      AndroidSnapshotRenderer(pool, timeouts = onlyTheLinkReadExpires) { it.awaitVisualState(Duration.INFINITE) }
    }
    assertEquals(SnapshotResult.Failed("Link extraction failed"), result)
  }

  private suspend fun render(markup: String): SnapshotBitmap =
    assertIs<SnapshotResult.Ready>(renderResult(markup)).bitmap

  private suspend fun renderResult(
    markup: String,
    rendererFor: (WebRendererPool<AndroidWebRenderer>) -> AndroidSnapshotRenderer = { AndroidSnapshotRenderer(it) },
  ): SnapshotResult {
    val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(markup))
    val environment = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = LINK_COLOR_ARGB),
      fontSizeCssPx = TEST_FONT_SIZE_CSS_PX,
      density = density,
      widthPx = TEST_WIDTH_PX,
      loadImages = false,
    )
    val page = WebDocument.build(rendered.tree, SnapshotDocument.baseStylesheet(environment, TEXT_COLOR_ARGB))

    lateinit var result: SnapshotResult
    withLiveWebViewEnvironment { env ->
      result = rendererFor(env.pool).render(
        SnapshotRequest(page = page, environment = environment, javaScriptRequested = false),
      )
    }
    return result
  }
}
