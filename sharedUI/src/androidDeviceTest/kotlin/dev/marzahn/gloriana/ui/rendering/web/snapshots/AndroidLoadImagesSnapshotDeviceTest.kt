package dev.marzahn.gloriana.ui.rendering.web.snapshots

import android.graphics.Bitmap
import android.graphics.Color
import android.webkit.WebView
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.logic.images.ImageRefusalReason
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebViewHardening
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebViewHardeningTarget
import dev.marzahn.gloriana.ui.rendering.web.BoundedWebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.HardenedWebChromeClient
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGateDecision
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGateStatus
import dev.marzahn.gloriana.ui.rendering.web.PoolWebViewClient
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TEST_WIDTH_PX = 720
private const val TEST_FONT_SIZE_CSS_PX = 16f
private const val LINK_COLOR_ARGB = 0xFF1A73E8.toInt()
private const val TEXT_COLOR_ARGB = 0xFF111111.toInt()
private const val IMAGE_SIDE_PX = 64
private const val GREEN_RED = 18
private const val GREEN_GREEN = 180
private const val GREEN_BLUE = 90
private const val MIN_OPAQUE_ALPHA = 200
private const val CHANNEL_TOLERANCE = 6
private const val PNG_QUALITY = 100
private const val CACHE_BYTES = 16L * 1_024L * 1_024L

@RunWith(AndroidJUnit4::class)
class AndroidLoadImagesSnapshotDeviceTest {
  @Test
  fun switchingLoadImagesDrawsAndStopsRemoteImageWithoutRestart() = runBlocking {
    val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    val greenArgb = Color.rgb(GREEN_RED, GREEN_GREEN, GREEN_BLUE)
    val allowImages = AtomicBoolean(false)
    val fetchCalls = AtomicInteger(0)
    val pool = createToggleableImagePool(
      context = context,
      pngBytes = solidPngBytes(IMAGE_SIDE_PX, IMAGE_SIDE_PX, greenArgb),
      allowImages = allowImages,
      fetchCalls = fetchCalls,
    )

    try {
      val renderer = AndroidSnapshotRenderer(pool)
      val cache = SnapshotCache(maxBytes = CACHE_BYTES)
      val offEnv = SnapshotEnvironment(
        theme = testSnapshotTheme(dark = false, linkColorArgb = LINK_COLOR_ARGB),
        fontSizeCssPx = TEST_FONT_SIZE_CSS_PX,
        density = context.resources.displayMetrics.density,
        widthPx = TEST_WIDTH_PX,
        loadImages = false,
      )
      val onEnv = offEnv.copy(loadImages = true)
      val key = SnapshotKey(htmlHash = "android-load-images-toggle", textColorArgb = TEXT_COLOR_ARGB)
      val page = buildRemoteImagePage(offEnv)

      val offResult = assertIs<SnapshotResult.Ready>(renderer.render(SnapshotRequest(page, offEnv)))
      assertTrue(cache.put(key, offEnv, offResult.bitmap))
      assertFalse(containsPixelColor(offResult.bitmap.image.asAndroidBitmap(), greenArgb))

      allowImages.set(true)
      assertNull(cache.get(key, onEnv))
      val onResult = assertIs<SnapshotResult.Ready>(renderer.render(SnapshotRequest(page, onEnv)))
      assertTrue(cache.put(key, onEnv, onResult.bitmap))
      assertTrue(containsPixelColor(onResult.bitmap.image.asAndroidBitmap(), greenArgb))

      allowImages.set(false)
      val callsBeforeOff = fetchCalls.get()
      assertNull(cache.get(key, offEnv))
      val offAgainResult = assertIs<SnapshotResult.Ready>(renderer.render(SnapshotRequest(page, offEnv)))
      assertTrue(cache.put(key, offEnv, offAgainResult.bitmap))
      assertTrue(fetchCalls.get() > callsBeforeOff)
      assertFalse(containsPixelColor(offAgainResult.bitmap.image.asAndroidBitmap(), greenArgb))
      assertEquals(1, cache.entryCount())
    } finally {
      pool.close()
    }
  }

  private fun createToggleableImagePool(
    context: android.content.Context,
    pngBytes: ByteArray,
    allowImages: AtomicBoolean,
    fetchCalls: AtomicInteger,
  ): WebRendererPool<AndroidWebRenderer> = BoundedWebRendererPool(capacity = 1) {
    withContext(Dispatchers.Main.immediate) {
      WebView.enableSlowWholeDocumentDraw()
      val webView = WebView(context)
      val client = PoolWebViewClient { _, _ ->
        fetchCalls.incrementAndGet()
        if (allowImages.get()) {
          ImageFetchResult.Loaded(pngBytes, "image/png")
        } else {
          ImageFetchResult.Refused(ImageRefusalReason.ImagesDisabled)
        }
      }
      AndroidWebViewHardening.applyTo(AndroidWebViewHardeningTarget(webView))
      webView.webChromeClient = HardenedWebChromeClient()
      webView.webViewClient = client
      AndroidWebRenderer(
        webView = webView,
        dark = false,
        client = client,
        evaluateJavaScript = { JavaScriptGateDecision(JavaScriptGateStatus.ProbeFailed) },
        mainDispatcher = Dispatchers.Main.immediate,
      )
    }
  }

  private fun buildRemoteImagePage(environment: SnapshotEnvironment) = WebDocument.build(
    assertIs<RenderTreeResult.Parsed>(
      RenderTree.parseHtml(
        """<p>Image test</p><img src="https://example.com/solid.png" alt="solid" width="64" height="64">""",
      ),
    ).tree,
    SnapshotDocument.baseStylesheet(environment, TEXT_COLOR_ARGB),
  )

  private fun solidPngBytes(width: Int, height: Int, argb: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(argb)
    return ByteArrayOutputStream().use { out ->
      bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, out)
      bitmap.recycle()
      out.toByteArray()
    }
  }

  private fun containsPixelColor(bitmap: Bitmap, expectedArgb: Int): Boolean {
    for (y in 0 until bitmap.height step 2) {
      for (x in 0 until bitmap.width step 2) {
        if (pixelMatches(bitmap.getPixel(x, y), expectedArgb)) return true
      }
    }
    return false
  }

  private fun pixelMatches(pixel: Int, expectedArgb: Int): Boolean {
    if (Color.alpha(pixel) <= MIN_OPAQUE_ALPHA) return false
    return abs(Color.red(pixel) - Color.red(expectedArgb)) <= CHANNEL_TOLERANCE &&
      abs(Color.green(pixel) - Color.green(expectedArgb)) <= CHANNEL_TOLERANCE &&
      abs(Color.blue(pixel) - Color.blue(expectedArgb)) <= CHANNEL_TOLERANCE
  }
}
