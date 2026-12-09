package dev.marzahn.gloriana.ui.rendering.blocks

import com.fleeksoft.ksoup.nodes.Element
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.ui.rendering.native.NativeInline
import dev.marzahn.gloriana.ui.rendering.native.collapseHtmlSpaces
import dev.marzahn.gloriana.ui.rendering.native.detailsSummaryInlines
import dev.marzahn.gloriana.ui.rendering.native.plainSummaryText
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree

internal fun detailsSummaryKey(inlines: List<NativeInline>): String =
  collapseHtmlSpaces(plainSummaryText(inlines)).trim()

internal fun detailsSummaryKey(element: Element): String = detailsSummaryKey(detailsSummaryInlines(element))

fun applyBlockStates(tree: RenderTree, states: BlockStates): RenderTree {
  val htmlStates = states.remembered.entries.mapNotNull { (kind, open) ->
    (kind as? BlockKind.Html)?.let { it.summary to open }
  }.toMap()
  if (htmlStates.isEmpty() || tree.body.select("details").isEmpty()) return tree
  val copy = tree.document.clone()
  var changed = false
  copy.body().select("details").forEach { element ->
    val remembered = htmlStates[detailsSummaryKey(element)] ?: return@forEach
    val currentlyOpen = element.hasAttr("open")
    if (remembered && !currentlyOpen) {
      element.attr("open", "")
      changed = true
    } else if (!remembered && currentlyOpen) {
      element.removeAttr("open")
      changed = true
    }
  }
  return if (changed) RenderTree(html = copy.body().html(), document = copy) else tree
}
