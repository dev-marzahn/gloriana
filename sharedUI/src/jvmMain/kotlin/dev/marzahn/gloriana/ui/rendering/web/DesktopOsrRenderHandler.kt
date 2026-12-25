package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntSize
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
import kotlin.math.ceil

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

internal fun effectiveOsrScale(density: Float): Double = density.toDouble().coerceAtLeast(1.0)

internal fun expectedOsrSizePx(logicalSize: Int, density: Float): Int =
  ceil(logicalSize.coerceAtLeast(1) * effectiveOsrScale(density)).toInt().coerceAtLeast(1)

internal class TargetBounds(expectedPx: IntSize, maxPx: IntSize = expectedPx) {
  private val widths = pixelRange(expectedPx.width, maxPx.width)
  private val heights = pixelRange(expectedPx.height, maxPx.height)

  fun matches(width: Int, height: Int): Boolean = width in widths && height in heights

  private fun pixelRange(expected: Int, max: Int): IntRange {
    val least = expected.coerceAtLeast(1)
    return least..max.coerceAtLeast(least)
  }
}

class DesktopViewport(logicalWidth: Int, logicalHeight: Int, val density: Float) {
  val logicalWidth: Int = logicalWidth.coerceAtLeast(1)
  val logicalHeight: Int = logicalHeight.coerceAtLeast(1)

  internal fun targetBounds(expectedPx: IntSize): TargetBounds = TargetBounds(
    expectedPx,
    maxPx = IntSize(expectedOsrSizePx(logicalWidth, density), expectedOsrSizePx(logicalHeight, density)),
  )
}

private class PaintWait(
  val bounds: TargetBounds,
  val deferred: CompletableDeferred<PaintedFrame>,
)

internal class DesktopOsrRenderHandler : CefRenderHandlerAdapter() {
  @Volatile private var viewWidth: Int = DEFAULT_VIEWPORT_WIDTH
  @Volatile private var viewHeight: Int = DEFAULT_VIEWPORT_HEIGHT
  @Volatile private var scaleFactor: Double = 1.0
  @Volatile private var paintWait: PaintWait? = null
  @Volatile private var transparentFallback: RawPaintFrame? = null
  @Volatile private var liveFrameSink: ((RawPaintFrame) -> Unit)? = null

  fun configureViewport(viewport: DesktopViewport) {
    viewWidth = viewport.logicalWidth
    viewHeight = viewport.logicalHeight
    scaleFactor = effectiveOsrScale(viewport.density)
  }

  fun armPaintWait(bounds: TargetBounds): CompletableDeferred<PaintedFrame> =
    CompletableDeferred<PaintedFrame>().also { deferred ->
      transparentFallback = null
      paintWait = PaintWait(bounds, deferred)
    }

  fun clearPaintWait() {
    paintWait = null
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
    if (popup || buffer == null || !hasValidFrameDimensions(buffer, width, height)) return
    val frameWait = paintWait?.takeIf { it.bounds.matches(width, height) }
    val sink = liveFrameSink
    if (frameWait != null || sink != null) {
      val raw = copyRawFrame(buffer, width, height)
      if (frameWait != null) {
        if (raw.hasOpaquePixel()) {
          if (frameWait.deferred.complete(PaintedFrame(raw.toImageBitmap(), raw.widthPx, raw.heightPx))) {
            paintWait = null
            transparentFallback = null
          }
        } else {
          transparentFallback = raw
        }
      }
      sink?.invoke(raw)
    }
  }
}

private fun hasValidFrameDimensions(buffer: ByteBuffer, width: Int, height: Int): Boolean {
  val byteCount = width.toLong() * height.toLong() * BYTES_PER_PIXEL
  return width > 0 && height > 0 && buffer.capacity().toLong() >= byteCount
}

private fun copyRawFrame(buffer: ByteBuffer, width: Int, height: Int): RawPaintFrame {
  val byteCount = width.toLong() * height.toLong() * BYTES_PER_PIXEL
  val bytes = ByteArray(byteCount.toInt())
  val view = buffer.duplicate()
  view.clear()
  view.get(bytes, 0, bytes.size)
  return RawPaintFrame(bytes, width, height)
}
