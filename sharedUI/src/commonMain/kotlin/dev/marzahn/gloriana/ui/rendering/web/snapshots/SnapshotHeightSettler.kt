package dev.marzahn.gloriana.ui.rendering.web.snapshots

import kotlin.math.ceil

class ContentHeight(val px: Int, val measured: Boolean)

internal object SnapshotHeightSettler {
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
