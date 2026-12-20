package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewFeature
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.withLiveWebViewEnvironment
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame

private const val TEST_WIDTH_PX = 360
private const val TEST_FONT_SIZE_CSS_PX = 16f
private const val LINK_COLOR_ARGB = 0xFF1A73E8.toInt()
private const val TEXT_COLOR_ARGB = 0xFF111111.toInt()
private const val LIGHT_SWATCH_ARGB = 0xFFEEEEEE.toInt()
private const val DARK_SWATCH_ARGB = 0xFF112233.toInt()
private const val SAMPLE_X_DIVISOR = 4

@RunWith(AndroidJUnit4::class)
class AndroidSnapshotDarkModeDeviceTest {
  @Test
  fun darkPickInLightSystemRendersPrefersColorSchemeDarkAndDropsPooledViews() = runBlocking {
    val markup = """<style>.box{display:grid;width:200px;height:80px;background:#EEEEEE;}""" +
      """@media (prefers-color-scheme: dark){.box{background:#112233;}}</style>""" +
      """<div class="box"></div>"""
    val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(markup))

    fun renderInMode(snapshotRenderer: AndroidSnapshotRenderer, dark: Boolean): Int {
      val environment = SnapshotEnvironment(
        theme = testSnapshotTheme(dark = dark, linkColorArgb = LINK_COLOR_ARGB),
        fontSizeCssPx = TEST_FONT_SIZE_CSS_PX,
        density = density,
        widthPx = TEST_WIDTH_PX,
        loadImages = false,
      )
      val page = WebDocument.build(rendered.tree, SnapshotDocument.baseStylesheet(environment, TEXT_COLOR_ARGB))
      val result = runBlocking {
        snapshotRenderer.render(SnapshotRequest(page = page, environment = environment, javaScriptRequested = false))
      }
      val bitmap = assertIs<SnapshotResult.Ready>(result).bitmap.image.asAndroidBitmap()
      return bitmap.getPixel(bitmap.width / SAMPLE_X_DIVISOR, bitmap.height / 2)
    }

    withLiveWebViewEnvironment { env ->
      val acquiredModes = mutableListOf<Boolean>()
      val acquiredRenderers = mutableListOf<AndroidWebRenderer>()
      val recordingPool = object : WebRendererPool<AndroidWebRenderer> by env.pool {
        override suspend fun acquire(dark: Boolean): AndroidWebRenderer {
          acquiredModes += dark
          return env.pool.acquire(dark).also { acquiredRenderers += it }
        }
      }
      val snapshotRenderer = AndroidSnapshotRenderer(recordingPool)
      assertEquals(LIGHT_SWATCH_ARGB, renderInMode(snapshotRenderer, dark = false))
      val darkPixel = renderInMode(snapshotRenderer, dark = true)
      assertEquals(LIGHT_SWATCH_ARGB, renderInMode(snapshotRenderer, dark = false))
      assertEquals(listOf(false, true, false), acquiredModes)
      assertEquals(listOf(false, true, false), acquiredRenderers.map { it.dark })
      assertNotSame(acquiredRenderers[0], acquiredRenderers[1])
      assertNotSame(acquiredRenderers[1], acquiredRenderers[2])
      assumeTrue(
        "WebView does not support FORCE_DARK (requires Chromium 76+)",
        WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK),
      )
      assertEquals(DARK_SWATCH_ARGB, darkPixel)
    }
  }
}
