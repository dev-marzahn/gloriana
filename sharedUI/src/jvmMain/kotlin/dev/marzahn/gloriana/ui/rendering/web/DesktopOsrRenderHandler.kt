package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.CompletableDeferred
import org.cef.browser.CefBrowser
import org.cef.handler.CefRenderHandlerAdapter
import org.cef.handler.CefScreenInfo
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.awt.Point
import java.awt.Rectangle
import java.nio.ByteBuffer

private const val DEFAULT_VIEWPORT_WIDTH = 640
private const val DEFAULT_VIEWPORT_HEIGHT = 120
private const val COLOR_DEPTH = 32
private const val COLOR_DEPTH_PER_COMPONENT = 8
private const val BYTES_PER_PIXEL = 4
private const val ALPHA_BYTE_OFFSET = 3

internal data class PaintedFrame(
  val bitmap: ImageBitmap,
  val widthPx: Int,
  val heightPx: Int,
)

internal class RawPaintFrame(
  private val bytes: ByteArray,
  val widthPx: Int,
  val heightPx: Int,
) {
  fun hasOpaquePixel(): Boolean {
    var alphaIndex = ALPHA_BYTE_OFFSET
    while (alphaIndex < bytes.size) {
      if (bytes[alphaIndex].toInt() != 0) return true
      alphaIndex += BYTES_PER_PIXEL
    }
    return false
  }

  fun toImageBitmap(): ImageBitmap = Image.makeRaster(
    imageInfo = ImageInfo(widthPx, heightPx, ColorType.BGRA_8888, ColorAlphaType.PREMUL),
    bytes = bytes,
    rowBytes = widthPx * BYTES_PER_PIXEL,
  ).use { it.toComposeImageBitmap() }
}

internal class DesktopOsrRenderHandler : CefRenderHandlerAdapter() {
  @Volatile private var viewWidth: Int = DEFAULT_VIEWPORT_WIDTH
  @Volatile private var viewHeight: Int = DEFAULT_VIEWPORT_HEIGHT
  @Volatile private var scaleFactor: Double = 1.0
  @Volatile private var targetMinWidthPx: Int = 1
  @Volatile private var targetMaxWidthPx: Int = Int.MAX_VALUE
  @Volatile private var targetMinHeightPx: Int = 1
  @Volatile private var targetMaxHeightPx: Int = Int.MAX_VALUE
  @Volatile private var paintDeferred: CompletableDeferred<PaintedFrame>? = null
  @Volatile private var transparentFallback: RawPaintFrame? = null
  @Volatile private var liveFrameSink: ((RawPaintFrame) -> Unit)? = null

  fun configureViewport(logicalWidth: Int, logicalHeight: Int, density: Float) {
    viewWidth = logicalWidth.coerceAtLeast(1)
    viewHeight = logicalHeight.coerceAtLeast(1)
    scaleFactor = density.toDouble().coerceAtLeast(1.0)
  }

  fun armPaintWait(
    expectedWidthPx: Int,
    expectedHeightPx: Int,
    maxWidthPx: Int = expectedWidthPx,
    maxHeightPx: Int = expectedHeightPx,
  ): CompletableDeferred<PaintedFrame> {
    targetMinWidthPx = expectedWidthPx.coerceAtLeast(1)
    targetMaxWidthPx = maxWidthPx.coerceAtLeast(targetMinWidthPx)
    targetMinHeightPx = expectedHeightPx.coerceAtLeast(1)
    targetMaxHeightPx = maxHeightPx.coerceAtLeast(targetMinHeightPx)
    transparentFallback = null
    val deferred = CompletableDeferred<PaintedFrame>()
    paintDeferred = deferred
    return deferred
  }

  fun clearPaintWait() {
    paintDeferred = null
    transparentFallback = null
  }

  val hasTransparentFallback: Boolean
    get() = transparentFallback != null

  fun takeTransparentFallback(): PaintedFrame? {
    val fallback = transparentFallback ?: return null
    transparentFallback = null
    return PaintedFrame(fallback.toImageBitmap(), fallback.widthPx, fallback.heightPx)
  }

  fun setLiveFrameSink(sink: ((RawPaintFrame) -> Unit)?) {
    liveFrameSink = sink
  }

  override fun getViewRect(browser: CefBrowser?): Rectangle =
    Rectangle(0, 0, viewWidth, viewHeight)

  override fun getScreenPoint(browser: CefBrowser?, viewPoint: Point?): Point =
    viewPoint ?: Point(0, 0)

  override fun getDeviceScaleFactor(browser: CefBrowser?): Double = scaleFactor

  override fun getScreenInfo(browser: CefBrowser?, screenInfo: CefScreenInfo?): Boolean {
    if (screenInfo == null) return false
    val rect = Rectangle(0, 0, viewWidth, viewHeight)
    screenInfo.Set(scaleFactor, COLOR_DEPTH, COLOR_DEPTH_PER_COMPONENT, false, rect, rect)
    return true
  }

  override fun onPaint(
    browser: CefBrowser?,
    popup: Boolean,
    dirtyRects: Array<out Rectangle>?,
    buffer: ByteBuffer?,
    width: Int,
    height: Int,
  ) {
    val pending = pendingCaptureIfMatched(width, height)
    val sink = liveFrameSink
    val wantsFrame = pending != null || sink != null
    val raw = if (!popup && buffer != null && wantsFrame) copyRawFrame(buffer, width, height) else null
    if (raw != null) {
      if (pending != null) {
        if (raw.hasOpaquePixel()) {
          if (pending.complete(PaintedFrame(raw.toImageBitmap(), raw.widthPx, raw.heightPx))) {
            paintDeferred = null
            transparentFallback = null
          }
        } else {
          transparentFallback = raw
        }
      }
      sink?.invoke(raw)
    }
  }

  private fun pendingCaptureIfMatched(width: Int, height: Int): CompletableDeferred<PaintedFrame>? =
    paintDeferred?.takeIf {
      width in targetMinWidthPx..targetMaxWidthPx && height in targetMinHeightPx..targetMaxHeightPx
    }
}

private fun copyRawFrame(buffer: ByteBuffer, width: Int, height: Int): RawPaintFrame? {
  val byteCount = width.toLong() * height.toLong() * BYTES_PER_PIXEL
  if (width <= 0 || height <= 0 || buffer.capacity().toLong() < byteCount) return null
  val bytes = ByteArray(byteCount.toInt())
  val view = buffer.duplicate()
  view.clear()
  view.get(bytes, 0, bytes.size)
  return RawPaintFrame(bytes, width, height)
}
