package dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles

import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotConstants

data class TileSlice(
  val index: Int,
  val offsetYPx: Int,
  val heightPx: Int,
) {
  init {
    require(index >= 0) { "index must be non-negative" }
    require(offsetYPx >= 0) { "offsetYPx must be non-negative" }
    require(heightPx > 0) { "heightPx must be positive" }
  }

  val bottomPx: Int get() = offsetYPx + heightPx
}

object TileLayout {
  fun isTiled(
    contentHeightPx: Int,
    maxSingleHeightPx: Int = SnapshotConstants.MAX_SNAPSHOT_HEIGHT_PX,
  ): Boolean = contentHeightPx > maxSingleHeightPx

  fun slicesFor(
    contentHeightPx: Int,
    maxSingleHeightPx: Int = SnapshotConstants.MAX_SNAPSHOT_HEIGHT_PX,
    maxTileHeightPx: Int = SnapshotConstants.MAX_TILE_HEIGHT_PX,
  ): List<TileSlice> {
    require(contentHeightPx > 0) { "contentHeightPx must be positive" }
    require(maxSingleHeightPx > 0) { "maxSingleHeightPx must be positive" }
    require(maxTileHeightPx > 0) { "maxTileHeightPx must be positive" }
    if (!isTiled(contentHeightPx, maxSingleHeightPx)) {
      return listOf(TileSlice(index = 0, offsetYPx = 0, heightPx = contentHeightPx))
    }
    val slices = mutableListOf<TileSlice>()
    var offset = 0
    var index = 0
    while (offset < contentHeightPx) {
      val height = minOf(maxTileHeightPx, contentHeightPx - offset)
      slices += TileSlice(index = index, offsetYPx = offset, heightPx = height)
      offset += height
      index++
    }
    return slices
  }

  fun activeSliceIndices(
    slices: List<TileSlice>,
    visibleLocalTopPx: Float,
    visibleLocalBottomPx: Float,
    prefetchPx: Float = (visibleLocalBottomPx - visibleLocalTopPx).coerceAtLeast(0f),
  ): IntRange {
    if (slices.isEmpty() || visibleLocalBottomPx <= visibleLocalTopPx) return IntRange.EMPTY
    val margin = prefetchPx.coerceAtLeast(0f)
    val bandTop = visibleLocalTopPx - margin
    val bandBottom = visibleLocalBottomPx + margin
    var first = -1
    var last = -1
    for (slice in slices) {
      if (slice.bottomPx > bandTop && slice.offsetYPx < bandBottom) {
        if (first == -1) first = slice.index
        last = slice.index
      }
    }
    return if (first == -1) IntRange.EMPTY else first..last
  }
}
