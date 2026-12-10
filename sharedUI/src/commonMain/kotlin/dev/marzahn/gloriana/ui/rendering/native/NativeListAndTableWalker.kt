package dev.marzahn.gloriana.ui.rendering.native

import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode

private const val ALPHABET_SIZE = 26
private const val MAX_ROMAN_EXCLUSIVE = 4000

private val RomanNumerals = listOf(
  1000 to "M",
  900 to "CM",
  500 to "D",
  400 to "CD",
  100 to "C",
  90 to "XC",
  50 to "L",
  40 to "XL",
  10 to "X",
  9 to "IX",
  5 to "V",
  4 to "IV",
  1 to "I",
)

private class ExtractedCheckbox(val checkbox: TaskCheckbox?, val remainingNodes: List<Node>)

internal fun formatOrderedMarker(number: Int, type: OrderedListType): String = when (type) {
  OrderedListType.Decimal -> "$number."
  OrderedListType.LowerAlpha -> "${toAlpha(number).lowercase()}."
  OrderedListType.UpperAlpha -> "${toAlpha(number)}."
  OrderedListType.LowerRoman -> "${toRoman(number).lowercase()}."
  OrderedListType.UpperRoman -> "${toRoman(number)}."
}

internal fun listBlock(element: Element, ordered: Boolean, css: BlockCss): NativeBlock.ItemList {
  val start = element.attr("start").trim().toIntOrNull() ?: 1
  val type = parseOrderedListType(element.attr("type"))
  val items = element.children().filter { it.normalName() == "li" }.map(::listItem)
  return NativeBlock.ItemList(ordered = ordered, start = start, listType = type, items = items, css = css)
}

internal fun tableBlock(element: Element, css: BlockCss): NativeBlock.Table {
  var caption: List<NativeInline>? = null
  val rows = mutableListOf<TableRow>()
  element.children().forEach { child ->
    when (child.normalName()) {
      "caption" -> caption = collectInlinesOnly(child.childNodes())
      "thead", "tbody", "tfoot" -> child.children()
        .filter { it.normalName() == "tr" }
        .forEach { rows += tableRow(it) }
      "tr" -> rows += tableRow(child)
    }
  }
  return NativeBlock.Table(caption = caption?.takeIf { it.isNotEmpty() }, rows = rows, css = css)
}

private fun listItem(element: Element): ListItem {
  val value = element.attr("value").trim().toIntOrNull()
  val css = parseBlockCss(element.attr("style"))
  val extracted = extractLeadingTaskCheckbox(element.childNodes())
  return ListItem(
    markerValue = value,
    task = extracted.checkbox,
    blocks = collectBlocks(extracted.remainingNodes),
    css = css,
  )
}

private fun extractLeadingTaskCheckbox(nodes: List<Node>): ExtractedCheckbox {
  val firstIndex = nodes.indexOfFirst { it !is TextNode || it.getWholeText().isNotBlank() }
  val first = nodes.getOrNull(firstIndex) as? Element
  return when {
    first == null -> ExtractedCheckbox(null, nodes)
    first.normalName() == "input" && isReadOnlyCheckbox(first) -> ExtractedCheckbox(
      checkbox = if (first.hasAttr("checked")) TaskCheckbox.Checked else TaskCheckbox.Unchecked,
      remainingNodes = nodes.drop(firstIndex + 1),
    )
    first.normalName() == "p" -> extractFromLeadingParagraph(first, firstIndex, nodes)
    else -> ExtractedCheckbox(null, nodes)
  }
}

private fun extractFromLeadingParagraph(
  paragraph: Element,
  index: Int,
  nodes: List<Node>,
): ExtractedCheckbox {
  val inner = extractLeadingTaskCheckbox(paragraph.childNodes())
  if (inner.checkbox == null) return ExtractedCheckbox(null, nodes)
  val replacement = Element("p").apply {
    paragraph.attributes().forEach { attr(it.key, it.value) }
    inner.remainingNodes.forEach { appendChild(it.clone()) }
  }
  val rest = nodes.toMutableList().apply { this[index] = replacement }
  return ExtractedCheckbox(inner.checkbox, rest)
}

private fun tableRow(element: Element): TableRow {
  val cells = element.children()
    .filter { it.normalName() == "th" || it.normalName() == "td" }
    .map { cell ->
      val cellCss = parseBlockCss(cell.attr("style"), cell.attr("align").ifBlank { null })
      TableCell(header = cell.normalName() == "th", blocks = collectBlocks(cell.childNodes()), css = cellCss)
    }
  return TableRow(cells)
}

private fun parseOrderedListType(type: String): OrderedListType = when (type.trim()) {
  "a" -> OrderedListType.LowerAlpha
  "A" -> OrderedListType.UpperAlpha
  "i" -> OrderedListType.LowerRoman
  "I" -> OrderedListType.UpperRoman
  else -> OrderedListType.Decimal
}

private fun toAlpha(number: Int): String {
  if (number <= 0) return number.toString()
  val out = StringBuilder()
  var remaining = number
  while (remaining > 0) {
    val zeroBased = (remaining - 1) % ALPHABET_SIZE
    out.append(('A'.code + zeroBased).toChar())
    remaining = (remaining - 1) / ALPHABET_SIZE
  }
  return out.reverse().toString()
}

private fun toRoman(number: Int): String {
  if (number <= 0 || number >= MAX_ROMAN_EXCLUSIVE) return number.toString()
  val out = StringBuilder()
  var remaining = number
  RomanNumerals.forEach { (value, numeral) ->
    while (remaining >= value) {
      out.append(numeral)
      remaining -= value
    }
  }
  return out.toString()
}
