package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.unit.IntSize
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveViewportSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.cef.browser.CefBrowser
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val BLANK_PAGE_LOAD_LIMIT: Duration = 2.seconds
private val CLEAR_SIZE_OVERRIDE_LIMIT: Duration = 5.seconds
private val PAINT_RETRY_INTERVAL: Duration = 500.milliseconds
private const val TRANSPARENT_BACKGROUND_OVERRIDE_PARAMS = """{"color":{"r":0,"g":0,"b":0,"a":0}}"""
private const val AWAIT_IMAGES_DECODED_SCRIPT = """
  Promise.all(Array.from(document.images).map(image => {
    image.loading = 'eager';
    return image.decode().catch(() => {});
  })).then(() => 'ok')
"""

internal class SnapshotPart(val offsetYPx: Int, val heightPx: Int) {
  fun topCssPx(density: Float): Double = offsetYPx / density.toDouble()
}

internal fun cssPxCovering(devicePx: Int, density: Float): Int = ceil(devicePx / density).toInt()

class DesktopWebRenderer internal constructor(
  private val session: DesktopBrowserSession,
  internal val loader: DesktopPageLoader,
  internal val renderHandler: DesktopOsrRenderHandler,
  internal val devTools: DesktopDevTools,
  private val blankPageLoadLimit: Duration = BLANK_PAGE_LOAD_LIMIT,
  private val decoding: CoroutineDispatcher = Dispatchers.IO,
) : WebRenderer, LiveViewportSurface {
  @Volatile private var hasDeviceMetricsOverride: Boolean = false

  internal val browser: CefBrowser get() = session.browser

  override val javaScriptEnabled: Boolean get() = loader.javaScriptEnabled

  override suspend fun load(
    page: WebPage,
    javaScriptRequested: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ) = loader.load(page, javaScriptRequested, onLinkTap)

  override suspend fun read(script: String): String? = devTools.askLivePageOrNull(script)

  override fun configureViewport(viewport: DesktopViewport) {
    renderHandler.configureViewport(viewport)
    browser.notifyScreenInfoChanged()
    browser.wasResized(viewport.logicalWidth, viewport.logicalHeight)
  }

  override fun invalidate() {
    browser.invalidate()
  }

  internal suspend fun captureSnapshot(
    viewport: DesktopViewport,
    part: SnapshotPart,
    timeout: Duration,
  ): ImageBitmap? {
    configureViewport(viewport)
    val metricsParams = buildJsonObject {
      put("width", viewport.logicalWidth)
      put("height", viewport.logicalHeight)
      put("deviceScaleFactor", viewport.density.toDouble())
      put("mobile", false)
    }.toString()
    hasDeviceMetricsOverride = true
    devTools.executeIdempotentCall(
      call = IdempotentDevToolsCall("Emulation.setDeviceMetricsOverride", metricsParams),
      limit = timeout,
    )
    devTools.executeIdempotentCall(
      call = IdempotentDevToolsCall(
        "Emulation.setDefaultBackgroundColorOverride",
        TRANSPARENT_BACKGROUND_OVERRIDE_PARAMS,
      ),
      limit = timeout,
    )
    val imagesDecoded = devTools.evaluateIdempotentString(
      AWAIT_IMAGES_DECODED_SCRIPT,
      limit = timeout,
      askAgainAfter = ASK_SLOW_WORK_AGAIN_AFTER,
      awaitPromise = true,
    )
    if (imagesDecoded == null) {
      return null
    }
    val screenshotParams = buildJsonObject {
      put("format", "png")
      put("captureBeyondViewport", true)
      put(
        "clip",
        buildJsonObject {
          put("x", 0)
          put("y", part.topCssPx(viewport.density))
          put("width", viewport.logicalWidth)
          put("height", cssPxCovering(part.heightPx, viewport.density))
          put("scale", 1.0)
        },
      )
    }.toString()
    val raw = devTools.executeIdempotentCall(
      call = IdempotentDevToolsCall("Page.captureScreenshot", screenshotParams),
      limit = timeout,
      askAgainAfter = ASK_SLOW_WORK_AGAIN_AFTER,
    )
    return DesktopJcefConfig.parseScreenshotPng(raw)?.let { bytes ->
      withContext(decoding) { decodeTopRows(bytes, part.heightPx) }
    }
  }

  internal fun setLiveFrameSink(sink: ((RawPaintFrame) -> Unit)?) {
    renderHandler.setLiveFrameSink(sink)
  }

  @Suppress("TooGenericExceptionCaught")
  override suspend fun reset() {
    letGoOfPage()
    val hadOverride = hasDeviceMetricsOverride
    hasDeviceMetricsOverride = false
    if (hadOverride) {
      try {
        devTools.executeIdempotentCall(
          call = IdempotentDevToolsCall("Emulation.clearDeviceMetricsOverride"),
          limit = CLEAR_SIZE_OVERRIDE_LIMIT,
        )
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (clearFailure: Exception) {
        failingAs({ loadFailure -> clearFailure.addSuppressed(loadFailure) }) {
          loader.loadAboutBlank(blankPageLoadLimit)
        }
        throw clearFailure
      }
    }
    loader.loadAboutBlank(blankPageLoadLimit)
  }

  override suspend fun destroy() {
    letGoOfPage()
    loader.stopWaiting()
    session.close()
  }

  private fun letGoOfPage() {
    loader.forgetPage()
    renderHandler.clearPaintWait()
    renderHandler.setLiveFrameSink(null)
  }
}

private fun decodeTopRows(pngBytes: ByteArray, heightPx: Int): ImageBitmap? = try {
  Image.makeFromEncoded(pngBytes).use { image ->
    if (image.width <= 0 || image.height < heightPx) {
      null
    } else {
      val rows = Bitmap().apply { allocN32Pixels(image.width, heightPx) }
      Canvas(rows).use { it.drawImage(image, 0f, 0f) }
      rows.setImmutable().asComposeImageBitmap()
    }
  }
} catch (_: IllegalArgumentException) {
  null
}

internal suspend fun DesktopWebRenderer.capturePaint(
  viewport: DesktopViewport,
  expectedPx: IntSize,
  timeout: Duration,
  allowTransparentFallback: Boolean = true,
): PaintedFrame? = renderHandler.awaitTargetPaint(
  viewport.targetBounds(expectedPx),
  timeout,
  allowTransparentFallback = allowTransparentFallback,
) {
  configureViewport(viewport)
  browser.invalidate()
}

internal suspend fun DesktopOsrRenderHandler.awaitTargetPaint(
  bounds: TargetBounds,
  timeout: Duration,
  retryInterval: Duration = PAINT_RETRY_INTERVAL,
  allowTransparentFallback: Boolean = true,
  requestPaint: () -> Unit,
): PaintedFrame? {
  val paintWait = armPaintWait(bounds)
  return try {
    withTimeoutOrNull(timeout) {
      var frame: PaintedFrame? = null
      var transparentSettled = false
      while (frame == null) {
        requestPaint()
        frame = withTimeoutOrNull(retryInterval) { paintWait.await() }
        if (frame == null && allowTransparentFallback && hasTransparentFallback) {
          if (transparentSettled) {
            frame = takeTransparentFallback()
          } else {
            transparentSettled = true
          }
        }
      }
      frame
    } ?: if (allowTransparentFallback) takeTransparentFallback() else null
  } finally {
    clearPaintWait()
  }
}
