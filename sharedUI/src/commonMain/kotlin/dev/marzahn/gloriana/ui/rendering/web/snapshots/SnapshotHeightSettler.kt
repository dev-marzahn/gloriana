package dev.marzahn.gloriana.ui.rendering.web.snapshots

import kotlin.math.ceil

internal object SnapshotHeightSettler {
  fun resolveContentHeightPx(
    contentHeightCss: Int,
    density: Float,
    fallbackHeightPx: Int,
  ): Int = if (contentHeightCss > 0) {
    ceil(contentHeightCss * density).toInt().coerceAtLeast(1)
  } else {
    fallbackHeightPx.coerceAtLeast(1)
  }
}
