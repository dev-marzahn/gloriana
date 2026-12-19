package dev.marzahn.gloriana.ui.rendering.web.snapshots

import android.graphics.Bitmap
import android.graphics.Color
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.ui.rendering.web.awaitLoadSettled
import dev.marzahn.gloriana.ui.rendering.web.awaitVisualState
import dev.marzahn.gloriana.ui.rendering.web.buildWebPageFromMarkdown
import dev.marzahn.gloriana.ui.rendering.web.fixtureGreeting
import dev.marzahn.gloriana.ui.rendering.web.withLiveWebViewEnvironment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val TEST_WIDTH_PX = 720
private const val TEST_FONT_SIZE_CSS_PX = 16f
private const val LINK_COLOR_ARGB = 0xFF1A73E8.toInt()
private const val TEXT_COLOR_ARGB = 0xFF111111.toInt()
private const val MIN_OPAQUE_ALPHA = 200
private const val CHANNEL_DELTA = 60
private const val MIN_BLUE_ADVANTAGE = 20

@RunWith(AndroidJUnit4::class)
class AndroidScriptSnapshotDeviceTest {
  @Test
  fun snapshotRendersFreshContentAfterPooledWebViewLeavesLiveWindow() = runBlocking {
    val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
    val environment = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = LINK_COLOR_ARGB),
      fontSizeCssPx = TEST_FONT_SIZE_CSS_PX,
      density = density,
      widthPx = TEST_WIDTH_PX,
      loadImages = false,
    )
    val stylesheet = SnapshotDocument.baseStylesheet(environment, TEXT_COLOR_ARGB)
    val redPage = buildWebPageFromMarkdown(
      """<div style="height:200px;background:#D93025;color:#FFFFFF;">Before live</div>""" +
        """<script>document.body.dataset.ran='1';</script>""",
      stylesheet,
    )
    val jsPage = buildWebPageFromMarkdown(fixtureGreeting("javascript"), stylesheet)

    withLiveWebViewEnvironment { env ->
      val snapshotRenderer = AndroidSnapshotRenderer(env.pool)

      ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
        val liveRenderer = env.pool.acquire()
        try {
          withContext(Dispatchers.Main.immediate) {
            scenario.onActivity { activity ->
              val container = FrameLayout(activity)
              activity.setContentView(container)
              container.addView(
                liveRenderer.webView,
                FrameLayout.LayoutParams(TEST_WIDTH_PX, TEST_WIDTH_PX),
              )
            }
          }
          liveRenderer.loadAndAwaitFinished(
            page = redPage,
            javaScriptRequested = true,
            timeout = 10.seconds,
          )
          liveRenderer.webView.awaitLoadSettled(jsEnabled = liveRenderer.javaScriptEnabled)
          liveRenderer.webView.awaitVisualState()
          withContext(Dispatchers.Main.immediate) {
            (liveRenderer.webView.parent as? ViewGroup)?.removeView(liveRenderer.webView)
          }
        } finally {
          env.pool.discard(liveRenderer)
        }
      }

      val afterLive = assertIs<SnapshotResult.Ready>(
        snapshotRenderer.render(
          SnapshotRequest(
            page = jsPage,
            environment = environment,
            javaScriptRequested = true,
          ),
        ),
      ).bitmap

      assertCenterPixelIsIndigo(afterLive.image.asAndroidBitmap())
    }
  }

  private fun assertCenterPixelIsIndigo(bitmap: Bitmap) {
    val pixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
    val a = Color.alpha(pixel)
    val r = Color.red(pixel)
    val g = Color.green(pixel)
    val b = Color.blue(pixel)
    assertTrue(a > MIN_OPAQUE_ALPHA, "Expected opaque indigo pixel, got argb=($a,$r,$g,$b)")
    assertTrue(
      b > r + MIN_BLUE_ADVANTAGE && b > g + MIN_BLUE_ADVANTAGE && r < CHANNEL_DELTA && g < CHANNEL_DELTA,
      "Expected Signal Counter indigo (#1e1b4b), got argb=($a,$r,$g,$b)",
    )
  }
}
