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

internal class SnapshotVariants(
  private val rendered: RenderedMessage.Rendered,
  private val details: WebDetails,
  private val messageKey: SnapshotKey,
  private val environment: SnapshotEnvironment,
  private val renderer: SnapshotRenderer,
  private val cache: SnapshotCache,
  private val scope: CoroutineScope,
  private val building: CoroutineDispatcher = Dispatchers.Default,
) {
  private var tappedTo: Map<String, Boolean>? = null

  fun variant(choices: Map<String, Boolean>): SnapshotVariant {
    val tree = details.withChoices(choices)
    val hash = if (tree === rendered.tree) rendered.htmlHash else sha256Hex(tree.html)
    val headStyle = SnapshotDocument.headStyle(environment, messageKey.textColorArgb)
    return SnapshotVariant(messageKey.copy(htmlHash = hash), choices, tree, headStyle, building)
  }

  fun tapped(towards: Map<String, Boolean>) {
    tappedTo = towards
  }

  fun tappedTowards(variant: SnapshotVariant): Boolean = variant.choices == tappedTo

  fun takeTapped(variant: SnapshotVariant): Boolean = tappedTowards(variant).also { tappedTo = null }

  suspend fun render(variant: SnapshotVariant): SnapshotResult = cache.getOrRender(variant.key, environment) {
    val request = SnapshotRequest(variant.page(), environment, variant.key.javaScriptRequested)
    renderer.render(request)
  }

  fun prefetch(choices: Map<String, Boolean>) {
    scope.launch { render(withContext(building) { variant(choices) }) }
  }
}
