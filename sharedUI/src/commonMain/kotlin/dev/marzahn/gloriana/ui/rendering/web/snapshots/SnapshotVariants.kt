package dev.marzahn.gloriana.ui.rendering.web.snapshots

import dev.marzahn.gloriana.ui.rendering.blocks.WebDetails
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.sha256Hex
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.web.document.HeadStyle
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.live.AsyncLazy
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TileSlice
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class SnapshotVariant(
  val key: SnapshotKey,
  val choices: Map<String, Boolean>,
  private val tree: RenderTree,
  private val headStyle: HeadStyle,
  private val building: CoroutineDispatcher = Dispatchers.Default,
) {
  private val page = AsyncLazy { build(headStyle) }

  suspend fun page(): WebPage = page.get()

  suspend fun livePage(motion: SectionMotion?): WebPage =
    if (motion == null) page() else build(headStyle.copy(sectionMotion = motion))

  private suspend fun build(style: HeadStyle): WebPage =
    withContext(building) { WebDocument.build(tree, style, key.javaScriptRequested) }
}

internal class VariantSnapshots(
  val environment: SnapshotEnvironment,
  private val renderer: SnapshotRenderer,
  private val cache: SnapshotCache,
) {
  fun seenBeforeNow(variant: SnapshotVariant): SnapshotSeenBefore? = cache.seenBeforeNow(variant.key, environment)

  suspend fun lastKnownHeightPx(variant: SnapshotVariant): Int? =
    cache.lastKnownHeightPx(variant.key.htmlHash, environment)

  suspend fun wholePage(variant: SnapshotVariant): SnapshotResult = cache.getOrRender(variant.key, environment) {
    val request = SnapshotRequest(variant.page(), environment, variant.key.javaScriptRequested)
    renderer.render(request)
  }

  suspend fun cachedTile(variant: SnapshotVariant, slice: TileSlice): SnapshotBitmap? =
    cache.get(variant.tileKey(slice), environment)
      ?.takeIf { it.heightPx == slice.heightPx && it.offsetYPx == slice.offsetYPx }

  suspend fun renderTile(variant: SnapshotVariant, slice: TileSlice): SnapshotBitmap? {
    val request = SnapshotRequest(
      page = variant.page(),
      environment = environment,
      javaScriptRequested = variant.key.javaScriptRequested,
      maxHeightPx = slice.heightPx,
      offsetYPx = slice.offsetYPx,
    )
    val rendered = renderer.render(request) as? SnapshotResult.Ready ?: return null
    cache.put(variant.tileKey(slice), environment, rendered.bitmap)
    return rendered.bitmap
  }

  private fun SnapshotVariant.tileKey(slice: TileSlice) = key.copy(tileIndex = slice.index)
}

internal class SnapshotVariants(
  private val rendered: RenderedMessage.Rendered,
  private val details: WebDetails,
  private val messageKey: SnapshotKey,
  val snapshots: VariantSnapshots,
  private val scope: CoroutineScope,
  private val building: CoroutineDispatcher = Dispatchers.Default,
) {
  private var tappedTo: Map<String, Boolean>? = null

  fun variant(choices: Map<String, Boolean>): SnapshotVariant {
    val tree = details.withChoices(choices)
    val hash = if (tree === rendered.tree) rendered.htmlHash else sha256Hex(tree.html)
    val headStyle = SnapshotDocument.headStyle(snapshots.environment, messageKey.textColorArgb)
    return SnapshotVariant(messageKey.copy(htmlHash = hash), choices, tree, headStyle, building)
  }

  fun tapped(towards: Map<String, Boolean>) {
    tappedTo = towards
  }

  fun tappedTowards(variant: SnapshotVariant): Boolean = variant.choices == tappedTo

  fun takeTapped(variant: SnapshotVariant): Boolean = tappedTowards(variant).also { tappedTo = null }

  fun prefetch(choices: Map<String, Boolean>) {
    scope.launch { snapshots.wholePage(withContext(building) { variant(choices) }) }
  }
}
