package dev.marzahn.gloriana.ui.rendering.web.snapshots

import dev.marzahn.gloriana.ui.rendering.blocks.WebDetails
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.sha256Hex
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import dev.marzahn.gloriana.ui.rendering.web.document.SectionStylesheet
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.live.AsyncLazy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class SnapshotVariant(
  val key: SnapshotKey,
  val choices: Map<String, Boolean>,
  private val tree: RenderTree,
  private val stylesheet: String,
) {
  private val page = AsyncLazy { build(stylesheet) }

  suspend fun page(): WebPage = page.get()

  suspend fun livePage(motion: SectionMotion?): WebPage =
    if (motion == null) page() else build(stylesheet + SectionStylesheet.motionCss(motion))

  private suspend fun build(headStyle: String): WebPage =
    withContext(Dispatchers.Default) { WebDocument.build(tree, headStyle, key.javaScriptRequested) }
}

internal class SnapshotVariants(
  private val rendered: RenderedMessage.Rendered,
  private val details: WebDetails,
  private val messageKey: SnapshotKey,
  private val environment: SnapshotEnvironment,
  private val renderer: SnapshotRenderer,
  private val cache: SnapshotCache,
  private val scope: CoroutineScope,
) {
  private var tappedTo: Map<String, Boolean>? = null

  fun variant(choices: Map<String, Boolean>): SnapshotVariant {
    val tree = details.withChoices(choices)
    val hash = if (tree === rendered.tree) rendered.htmlHash else sha256Hex(tree.html)
    val stylesheet = SnapshotDocument.baseStylesheet(environment, messageKey.textColorArgb)
    return SnapshotVariant(messageKey.copy(htmlHash = hash), choices, tree, stylesheet)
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
    scope.launch { render(withContext(Dispatchers.Default) { variant(choices) }) }
  }
}
