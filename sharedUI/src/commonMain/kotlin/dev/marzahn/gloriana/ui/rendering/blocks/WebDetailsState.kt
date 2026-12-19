package dev.marzahn.gloriana.ui.rendering.blocks

import com.fleeksoft.ksoup.nodes.Element
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.ui.rendering.native.NativeInline
import dev.marzahn.gloriana.ui.rendering.native.collapseHtmlSpaces
import dev.marzahn.gloriana.ui.rendering.native.detailsSummaryInlines
import dev.marzahn.gloriana.ui.rendering.native.plainSummaryText
import dev.marzahn.gloriana.ui.rendering.pipeline.sha256Hex
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree

internal fun detailsSummaryKey(inlines: List<NativeInline>): String =
  collapseHtmlSpaces(plainSummaryText(inlines)).trim()

internal fun detailsSummaryKey(element: Element): String = detailsSummaryKey(detailsSummaryInlines(element))

internal const val DETAIL_KEY = "data-gloriana-section"

internal class WebDetails(val tree: RenderTree, val kinds: Map<String, BlockKind.Html>) {
  fun choices(states: BlockStates): Map<String, Boolean> = buildMap {
    kinds.forEach { (id, kind) -> states.remembered[kind]?.let { put(id, it) } }
  }

  fun withChoices(choices: Map<String, Boolean>): RenderTree {
    if (choices.isEmpty()) return tree
    val body = tree.freshBody()
    body.select("details").forEach { element ->
      choices[element.attr(DETAIL_KEY)]?.let { open ->
        if (open) element.attr("open", "") else element.removeAttr("open")
      }
    }
    return RenderTree(body.html())
  }
}

internal fun indexWebDetails(tree: RenderTree, fallback: String): WebDetails {
  if (!tree.html.contains("<details", ignoreCase = true)) return WebDetails(tree, emptyMap())
  val body = tree.freshBody()
  val kinds = mutableMapOf<String, BlockKind.Html>()
  body.select("details").forEach { element ->
    val kind = BlockKind.Html(detailsSummaryKey(element))
    val id = sha256Hex(kind.summary)
    kinds[id] = kind
    element.removeAttr("name")
    element.attr(DETAIL_KEY, id)
    if (element.children().none { it.normalName() == "summary" }) {
      element.prependElement("summary").text(fallback)
    }
  }
  return WebDetails(if (kinds.isEmpty()) tree else RenderTree(body.html()), kinds)
}
