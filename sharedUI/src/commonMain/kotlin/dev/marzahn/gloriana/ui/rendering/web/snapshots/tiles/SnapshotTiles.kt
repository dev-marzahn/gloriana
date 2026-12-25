package dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotActions
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotConstants
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotTile
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotVariant
import dev.marzahn.gloriana.ui.rendering.web.snapshots.VariantSnapshots
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

internal data class VisibleBand(
  val localTopPx: Float,
  val localBottomPx: Float,
  val viewportHeightPx: Float,
)

internal class SnapshotTiles(first: SnapshotBitmap) {
  val slices = TileLayout.slicesFor(first.contentHeightPx)
  val loaded = mutableStateMapOf<Int, SnapshotBitmap>()

  init {
    if (first.offsetYPx == 0 && first.heightPx == slices.first().heightPx) loaded[0] = first
  }

  suspend fun prepare(
    previousHeightPx: Int,
    visibleBand: VisibleBand?,
    variant: SnapshotVariant,
    snapshots: VariantSnapshots,
  ): Boolean {
    val targets = requiredSliceRanges(slices, previousHeightPx, visibleBand)
    for (range in targets) load(range, variant, snapshots)
    return targets.all { range -> range.all { it in loaded } }
  }

  suspend fun keepOnly(active: IntRange, variant: SnapshotVariant, snapshots: VariantSnapshots) {
    loaded.keys.toList().filter { it !in active }.forEach { loaded.remove(it) }
    load(active, variant, snapshots)
  }

  private suspend fun load(range: IntRange, variant: SnapshotVariant, snapshots: VariantSnapshots) {
    for (index in range) {
      val slice = slices.getOrNull(index) ?: continue
      val cached = snapshots.cachedTile(variant, slice)
      if (cached != null) {
        loaded[index] = cached
      } else if (loaded[index]?.heightPx != slice.heightPx) {
        snapshots.renderTile(variant, slice)?.let { loaded[index] = it }
      }
    }
  }

  companion object {
    fun requiredSliceRanges(
      slices: List<TileSlice>,
      previousHeightPx: Int,
      visibleBand: VisibleBand?,
    ): List<IntRange> {
      if (slices.isEmpty()) return emptyList()
      val nextHeightPx = slices.last().bottomPx.toFloat()
      return if (visibleBand == null) {
        val fallback = SnapshotConstants.MAX_SNAPSHOT_HEIGHT_PX.toFloat()
        val bottomStart = (nextHeightPx - fallback).coerceAtLeast(0f)
        distinctNonEmpty(
          TileLayout.activeSliceIndices(slices, 0f, fallback, prefetchPx = 0f),
          TileLayout.activeSliceIndices(slices, bottomStart, nextHeightPx, prefetchPx = 0f),
        )
      } else {
        val visibleHeight = (visibleBand.localBottomPx - visibleBand.localTopPx)
          .coerceAtLeast(visibleBand.viewportHeightPx)
          .coerceAtLeast(1f)
        val topRange = TileLayout.activeSliceIndices(
          slices = slices,
          visibleLocalTopPx = visibleBand.localTopPx.coerceIn(0f, nextHeightPx),
          visibleLocalBottomPx = (visibleBand.localTopPx + visibleHeight).coerceAtMost(nextHeightPx),
          prefetchPx = 0f,
        )
        val distFromBottom = (previousHeightPx - visibleBand.localBottomPx).coerceAtLeast(0f)
        val bottomEnd = (nextHeightPx - distFromBottom).coerceIn(0f, nextHeightPx)
        val bottomStart = (bottomEnd - visibleHeight).coerceAtLeast(0f)
        val bottomRange = TileLayout.activeSliceIndices(
          slices = slices,
          visibleLocalTopPx = bottomStart,
          visibleLocalBottomPx = bottomEnd,
          prefetchPx = 0f,
        )
        distinctNonEmpty(topRange, bottomRange)
      }
    }

    private fun distinctNonEmpty(vararg ranges: IntRange): List<IntRange> =
      ranges.filterNot { it.isEmpty() }.distinct()
  }
}

@Composable
internal fun TiledSnapshotColumn(
  variant: SnapshotVariant,
  snapshots: VariantSnapshots,
  tiles: SnapshotTiles,
  actions: SnapshotActions?,
  modifier: Modifier = Modifier,
) {
  val slices = tiles.slices
  var activeRange by remember(tiles) { mutableStateOf(IntRange.EMPTY) }

  LaunchedEffect(activeRange, variant.key, snapshots.environment) {
    if (!activeRange.isEmpty()) tiles.keepOnly(activeRange, variant, snapshots)
  }

  Column(
    modifier
      .fillMaxWidth()
      .clip(GlorianaTheme.shapes.control)
      .onGloballyPositioned { coords ->
        val visible = coords.boundsInWindow(clipBounds = true)
        val containerTop = coords.positionInWindow().y
        val next = TileLayout.activeSliceIndices(
          slices = slices,
          visibleLocalTopPx = visible.top - containerTop,
          visibleLocalBottomPx = visible.bottom - containerTop,
        )
        if (next != activeRange) {
          activeRange = next
        }
      },
  ) {
    for (slice in slices) {
      TileSlot(slice, tiles.loaded[slice.index], actions)
    }
  }
}

@Composable
private fun TileSlot(
  slice: TileSlice,
  bitmap: SnapshotBitmap?,
  actions: SnapshotActions?,
) {
  val tileHeightDp = with(LocalDensity.current) { slice.heightPx.toDp() }
  if (bitmap != null) {
    SnapshotTile(
      bitmap,
      actions,
      modifier = Modifier
        .fillMaxWidth()
        .height(tileHeightDp)
        .testTag("tile-image-${slice.index}"),
    )
  } else {
    Box(
      Modifier
        .fillMaxWidth()
        .height(tileHeightDp)
        .background(GlorianaTheme.colors.surface2)
        .testTag("tile-placeholder-${slice.index}"),
    )
  }
}
