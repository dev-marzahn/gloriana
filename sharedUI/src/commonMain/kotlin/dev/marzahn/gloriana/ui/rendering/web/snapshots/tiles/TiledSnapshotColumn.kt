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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotActions
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotKey
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotTile
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

@Composable
internal fun TiledSnapshotColumn(
  htmlHash: String,
  textColorArgb: Int,
  javaScriptRequested: Boolean,
  environment: SnapshotEnvironment,
  contentHeightPx: Int,
  initialTile0: SnapshotBitmap,
  actions: SnapshotActions?,
  buildPage: suspend () -> WebPage,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
  modifier: Modifier = Modifier,
) {
  val latestBuildPage by rememberUpdatedState(buildPage)
  val slices = remember(contentHeightPx) { TileLayout.slicesFor(contentHeightPx) }
  val loadedTiles = remember(htmlHash, textColorArgb, javaScriptRequested, environment, slices) {
    mutableStateMapOf<Int, SnapshotBitmap>().apply {
      if (initialTile0.offsetYPx == 0 && initialTile0.heightPx == slices.first().heightPx) {
        put(0, initialTile0)
      }
    }
  }
  var activeRange by remember(slices) {
    mutableStateOf(0..minOf(1, slices.lastIndex))
  }

  LaunchedEffect(activeRange, htmlHash, textColorArgb, javaScriptRequested, environment) {
    syncActiveTiles(
      slices = slices,
      activeRange = activeRange,
      htmlHash = htmlHash,
      textColorArgb = textColorArgb,
      javaScriptRequested = javaScriptRequested,
      environment = environment,
      buildPage = latestBuildPage,
      renderer = renderer,
      cache = cache,
      loadedTiles = loadedTiles,
    )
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
      TileSlot(slice, loadedTiles[slice.index], actions)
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
      bitmap, actions,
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

private suspend fun syncActiveTiles(
  slices: List<TileSlice>,
  activeRange: IntRange,
  htmlHash: String,
  textColorArgb: Int,
  javaScriptRequested: Boolean,
  environment: SnapshotEnvironment,
  buildPage: suspend () -> WebPage,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
  loadedTiles: MutableMap<Int, SnapshotBitmap>,
) {
  loadedTiles.keys.toList().filter { it !in activeRange }.forEach { loadedTiles.remove(it) }
  var builtPage: WebPage? = null
  for (index in activeRange) {
    val slice = slices.getOrNull(index) ?: continue
    val key = SnapshotKey(
      htmlHash = htmlHash,
      textColorArgb = textColorArgb,
      tileIndex = slice.index,
      javaScriptRequested = javaScriptRequested,
    )
    val cached = cache.get(key, environment)
    if (cached != null && cached.heightPx == slice.heightPx && cached.offsetYPx == slice.offsetYPx) {
      loadedTiles[slice.index] = cached
    } else if (loadedTiles[slice.index]?.heightPx != slice.heightPx) {
      val page = builtPage ?: buildPage().also { builtPage = it }
      val request = SnapshotRequest(
        page = page,
        environment = environment,
        javaScriptRequested = javaScriptRequested,
        maxHeightPx = slice.heightPx,
        offsetYPx = slice.offsetYPx,
      )
      val result = renderer.render(request)
      if (result is SnapshotResult.Ready) {
        cache.put(key, environment, result.bitmap)
        loadedTiles[slice.index] = result.bitmap
      }
    }
  }
}
