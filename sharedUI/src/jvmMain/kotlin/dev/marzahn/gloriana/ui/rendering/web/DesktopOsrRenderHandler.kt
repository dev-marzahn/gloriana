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

internal data class PaintedFrame(
  val bitmap: ImageBitmap,
  val widthPx: Int,
  val heightPx: Int,
)

internal class DesktopOsrRenderHandler : CefRenderHandlerAdapter() {
  @Volatile private var viewWidth: Int = DEFAULT_VIEWPORT_WIDTH
  @Volatile private var viewHeight: Int = DEFAULT_VIEWPORT_HEIGHT
  @Volatile private var scaleFactor: Double = 1.0
  @Volatile private var targetMinWidthPx: Int = 1
  @Volatile private var targetMinHeightPx: Int = 1
  @Volatile private var paintDeferred: CompletableDeferred<PaintedFrame>? = null

  fun configureViewport(logicalWidth: Int, logicalHeight: Int, density: Float) {
    viewWidth = logicalWidth.coerceAtLeast(1)
    viewHeight = logicalHeight.coerceAtLeast(1)
    scaleFactor = density.toDouble().coerceAtLeast(1.0)
  }

  fun armPaintWait(expectedWidthPx: Int, expectedHeightPx: Int): CompletableDeferred<PaintedFrame> {
    targetMinWidthPx = expectedWidthPx.coerceAtLeast(1)
    targetMinHeightPx = expectedHeightPx.coerceAtLeast(1)
    val deferred = CompletableDeferred<PaintedFrame>()
    paintDeferred = deferred
    return deferred
  }

  fun clearPaintWait() {
    paintDeferred = null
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
    val pending = paintDeferred
    if (pending == null || !isPaintCandidate(popup, buffer, width, height)) return
    val frame = copyPaintFrame(requireNotNull(buffer), width, height) ?: return
    if (pending.complete(frame)) {
      paintDeferred = null
    }
  }

  private fun isPaintCandidate(popup: Boolean, buffer: ByteBuffer?, width: Int, height: Int): Boolean {
    val hasValidBuffer = !popup && buffer != null && width > 0
    val matchesTarget = width >= targetMinWidthPx && height >= targetMinHeightPx
    return hasValidBuffer && matchesTarget
  }

  private fun copyPaintFrame(buffer: ByteBuffer, width: Int, height: Int): PaintedFrame? {
    val byteCount = width * height * BYTES_PER_PIXEL
    if (buffer.capacity() < byteCount) return null
    val bytes = ByteArray(byteCount)
    val view = buffer.duplicate()
    view.clear()
    view.get(bytes, 0, byteCount)
    val image = Image.makeRaster(
      imageInfo = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL),
      bytes = bytes,
      rowBytes = width * BYTES_PER_PIXEL,
    ).use { it.toComposeImageBitmap() }
    return PaintedFrame(image, width, height)
  }
}
