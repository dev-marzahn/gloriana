package dev.marzahn.gloriana.ui.rendering.web.live

private const val MAX_HEIGHT_PX = 12_288
private const val MAX_SURFACE_PIXELS = 16 * 1024 * 1024
private const val MAX_RESIZE_PASSES = 4

internal fun liveHeightLimit(widthPx: Int): Int =
  (MAX_SURFACE_PIXELS / widthPx.coerceAtLeast(1)).coerceIn(1, MAX_HEIGHT_PX)

internal fun liveHeightPx(heightPx: Int, widthPx: Int): Int = heightPx.coerceIn(1, liveHeightLimit(widthPx))

internal class LivePageHeight(initial: Int, private val limit: Int) {
  var current = initial.coerceIn(1, limit)
    private set
  private var remainingResizes = MAX_RESIZE_PASSES
  private var rejectedHeight: Int? = null

  fun follow(measured: Int): Boolean {
    val next = measured.coerceIn(1, limit)
    if (next == rejectedHeight) return false
    val resize = next != current && remainingResizes > 0
    if (resize) {
      rejectedHeight = null
      remainingResizes--
      current = next
    } else {
      rejectedHeight = if (next == current) null else next
      remainingResizes = MAX_RESIZE_PASSES
    }
    return resize
  }
}
