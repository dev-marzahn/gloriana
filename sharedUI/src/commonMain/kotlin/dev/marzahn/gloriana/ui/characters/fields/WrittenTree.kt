package dev.marzahn.gloriana.ui.characters.fields

import com.fleeksoft.ksoup.nodes.CDataNode
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode
import dev.marzahn.gloriana.ui.rendering.tree.MAX_NESTING
import dev.marzahn.gloriana.ui.rendering.tree.PositionedRenderTree
import dev.marzahn.gloriana.ui.rendering.tree.SourceSpan

private val UncountedTags = setOf("li", "p")
private const val ELEMENTS_PER_LEVEL = 4

private data class Depth(val levels: Int, val elements: Int) {
  fun into(name: String, nests: Boolean) =
    Depth(if (!nests || name in UncountedTags) levels else levels + 1, elements + 1)

  val tooDeep: Boolean get() = levels > MAX_NESTING || elements > MAX_NESTING * ELEMENTS_PER_LEVEL
}

internal fun writtenTree(tree: PositionedRenderTree, rawText: Map<String, RawTextElement>): List<Part> =
  WrittenTreeBuilder(tree, rawText).children(tree.body, 0, tree.html.length, Depth(0, 0))

private class WrittenTreeBuilder(
  private val tree: PositionedRenderTree,
  private val rawText: Map<String, RawTextElement>,
) {
  private val furthestOffsets = computeFurthestWrittenOffsets(tree)

  fun children(parent: Node, from: Int, to: Int, depth: Depth): List<Part> {
    val parts = mutableListOf<Part>()
    var cursor = from
    parent.childNodes().forEach { node ->
      val start = tree.spanOf(node.sourceRange())?.start ?: 0
      if (start > cursor) parts += Part.Written(source(cursor, start))
      parts += parts(node, depth)
      cursor = maxOf(cursor, furthestWrittenOffset(node))
    }
    if (to > cursor) parts += Part.Written(source(cursor, to))
    return parts
  }

  private fun parts(node: Node, depth: Depth): List<Part> = when (node) {
    is CDataNode -> listOf(Part.Written(slice(node)))
    is TextNode -> listOf(Part.Text(restored(node.getWholeText())))
    is Element -> element(node, depth)
    else -> lifted(node) ?: listOf(Part.Written(slice(node)))
  }

  private fun lifted(node: Node): List<Part>? =
    rawText[tree.slice(node.sourceRange())]?.let {
      listOf(Part.Written(it.open), Part.Text(it.content), Part.Written(it.close))
    }

  private fun restored(text: String): String =
    rawText.entries.fold(text) { result, (placeholder, element) -> result.replace(placeholder, element.original) }

  private fun source(from: Int, to: Int): String = restored(tree.html.substring(from, to))

  private fun source(span: SourceSpan): String = source(span.start, span.end)

  private fun element(element: Element, parentDepth: Depth): List<Part> {
    val name = element.normalName()
    val endSpan = element.endSourceRange().takeUnless { it.isImplicit() }?.let(tree::spanOf)
    val markerOnly = endSpan == null && name !in ListedTags && name !in VoidTags
    val depth = parentDepth.into(name, nests = !markerOnly)
    return if (depth.tooDeep) {
      val start = tree.spanOf(element.sourceRange())?.start ?: 0
      listOf(Part.Written(source(start, furthestWrittenOffset(element))))
    } else {
      shaped(element, endSpan, markerOnly, depth)
    }
  }

  private fun shaped(element: Element, endSpan: SourceSpan?, markerOnly: Boolean, depth: Depth): List<Part> {
    val name = element.normalName()
    val startSpan = tree.spanOf(element.sourceRange())
    val contentEnd = endSpan?.start ?: furthestWrittenOffset(element)
    val innerStart = startSpan?.end ?: contentEnd
    val inner = children(element, innerStart, contentEnd, depth)
    val start = startSpan?.let(::source).orEmpty()
    if (markerOnly) return listOf(Part.Written(start)) + inner
    val tag = Part.Tag(
      name = name,
      attributes = element.attributes().associate { it.key to restored(it.value) },
      start = start,
      end = endSpan?.let(::source),
      children = inner,
    )
    return when (name) {
      in VoidTags -> listOf(tag.copy(children = emptyList())) + inner
      "li" -> splitAtNestedItems(tag)
      else -> listOf(tag)
    }
  }

  private fun slice(node: Node): String = restored(tree.slice(node.sourceRange()))

  private fun furthestWrittenOffset(node: Node): Int = furthestOffsets.getValue(node)
}

private fun computeFurthestWrittenOffsets(tree: PositionedRenderTree): Map<Node, Int> {
  val order = ArrayDeque<Node>()
  val stack = ArrayDeque<Node>()
  stack.addLast(tree.body)
  while (stack.isNotEmpty()) {
    val node = stack.removeLast()
    order.addFirst(node)
    node.childNodes().forEach(stack::addLast)
  }
  val offsets = mutableMapOf<Node, Int>()
  for (node in order) {
    val ownEnd = when (node) {
      is Element -> tree.spanOf(node.endSourceRange())?.end ?: 0
      else -> 0
    }
    var furthest = maxOf(tree.spanOf(node.sourceRange())?.end ?: 0, ownEnd)
    for (child in node.childNodes()) {
      furthest = maxOf(furthest, offsets.getValue(child))
    }
    offsets[node] = furthest
  }
  return offsets
}

private fun splitAtNestedItems(item: Part.Tag): List<Part> {
  val result = mutableListOf<Part>()
  var segment = mutableListOf<Part>()
  var current = item
  fun flush() {
    val written = current === item || segment.any { it !is Part.Text || it.text.isNotBlank() }
    if (written) result += current.copy(children = segment)
    current = Part.Tag("li", emptyMap(), start = "", end = null, children = emptyList())
    segment = mutableListOf()
  }
  item.children.forEach { child ->
    if (child is Part.Tag && child.name == "li") {
      flush()
      result += child
    } else {
      segment += child
    }
  }
  flush()
  return result
}
