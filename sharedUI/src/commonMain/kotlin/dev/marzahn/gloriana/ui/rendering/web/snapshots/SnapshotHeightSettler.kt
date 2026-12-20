package dev.marzahn.gloriana.ui.rendering.web.snapshots

import kotlin.math.ceil

private const val FRAMES_FOR_AN_UNREPORTED_HEIGHT = 10

internal class ContentHeight(val px: Int, val measured: Boolean)

internal object SnapshotHeightSettler {
  suspend fun settleContentHeight(
    contentHeightCss: () -> Int,
    nextFrame: suspend () -> Unit,
    density: Float,
    fallbackHeightPx: Int,
  ): ContentHeight {
    var reported = contentHeightCss()
    var framesLeft = FRAMES_FOR_AN_UNREPORTED_HEIGHT
    while (reported <= 0 && framesLeft-- > 0) {
      nextFrame()
      reported = contentHeightCss()
    }
    return resolveContentHeight(reported, density, fallbackHeightPx)
  }

  fun resolveContentHeight(
    contentHeightCss: Int,
    density: Float,
    fallbackHeightPx: Int,
  ): ContentHeight = if (contentHeightCss > 0) {
    ContentHeight(ceil(contentHeightCss * density).toInt().coerceAtLeast(1), measured = true)
  } else {
    ContentHeight(fallbackHeightPx.coerceAtLeast(1), measured = false)
  }
}
