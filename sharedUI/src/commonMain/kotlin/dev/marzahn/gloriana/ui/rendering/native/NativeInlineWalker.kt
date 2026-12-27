package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.fleeksoft.ksoup.nodes.CDataNode
import com.fleeksoft.ksoup.nodes.Comment
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode
import com.fleeksoft.ksoup.nodes.XmlDeclaration
import dev.marzahn.gloriana.ui.rendering.links.MessageLinkUrl
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier1Subset

private const val SMALL_FACTOR = 0.85f
private const val SCRIPT_FACTOR = 0.75f
private const val SCRIPT_SHIFT = 0.33f

private val BoldText = InlineCss(fontWeight = FontWeight.Bold)
private val ItalicText = InlineCss(fontStyle = FontStyle.Italic)
private val UnderlinedText = InlineCss(textDecoration = TextDecoration.Underline)
private val StruckText = InlineCss(textDecoration = TextDecoration.LineThrough)
private val SmallText = InlineCss(fontSize = FontSize(FontSizeStart.Parent, SMALL_FACTOR))
private val ScriptText = InlineCss(fontSize = FontSize(FontSizeStart.Parent, SCRIPT_FACTOR))

private val InlineTagStyles: Map<String, NativeInlineStyle> = mapOf(
  "b" to NativeInlineStyle(BoldText),
  "strong" to NativeInlineStyle(BoldText),
  "i" to NativeInlineStyle(ItalicText),
  "em" to NativeInlineStyle(ItalicText, isNarration = true),
  "cite" to NativeInlineStyle(ItalicText),
  "u" to NativeInlineStyle(UnderlinedText),
  "ins" to NativeInlineStyle(UnderlinedText),
  "s" to NativeInlineStyle(StruckText),
  "del" to NativeInlineStyle(StruckText),
  "mark" to NativeInlineStyle(mark = true),
  "small" to NativeInlineStyle(SmallText),
  "sub" to NativeInlineStyle(ScriptText, baselineShift = -SCRIPT_SHIFT),
  "sup" to NativeInlineStyle(ScriptText, baselineShift = SCRIPT_SHIFT),
  "q" to NativeInlineStyle(quoted = true),
  "abbr" to NativeInlineStyle(),
  "span" to NativeInlineStyle(),
)

internal fun isReadOnlyCheckbox(element: Element): Boolean =
  element.attr("type").trim().equals("checkbox", ignoreCase = true) && element.hasAttr("disabled")

internal fun collectInlineNode(
  node: Node,
  target: MutableList<NativeInline>,
  blockOut: MutableList<NativeBlock>,
  flush: () -> Unit,
) {
  when (node) {
    is TextNode -> {
      val normalized = collapseHtmlSpaces(node.getWholeText())
      if (normalized.isNotEmpty()) target += NativeInline.Text(normalized)
    }
    is Comment, is CDataNode, is XmlDeclaration -> {
      val raw = node.outerHtml()
      if (raw.isNotBlank()) target += NativeInline.AsWritten(raw)
    }
    is Element -> collectInlineElement(node, target, blockOut, flush)
  }
}

internal fun collectInlinesOnly(nodes: List<Node>): List<NativeInline> {
  val target = mutableListOf<NativeInline>()
  val ignoredBlocks = mutableListOf<NativeBlock>()
  nodes.forEach { node -> collectInlineNode(node, target, ignoredBlocks) {} }
  return target.trimmed()
}

internal fun List<NativeInline>.trimmed(): List<NativeInline> {
  val edges = dropWhile { it == NativeInline.LineBreak }.dropLastWhile { it == NativeInline.LineBreak }
  if (edges.isEmpty()) return emptyList()
  return edges.trimEdge(first = true).trimEdge(first = false).filterNot(NativeInline::isEmptyText)
}

private fun collectInlineElement(
  element: Element,
  target: MutableList<NativeInline>,
  blockOut: MutableList<NativeBlock>,
  flush: () -> Unit,
) {
  val name = element.normalName()
  when {
    name == "img" -> {
      flush()
      blockOut += imageBlock(element, parseBlockCss(element.attr("style")))
    }
    name in Tier1Subset.BlockElements -> {
      flush()
      blockOut += blockFor(element)
    }
    name == "br" -> target += NativeInline.LineBreak
    name == "code" -> target += NativeInline.Code(element.wholeText())
    name == "input" -> target += if (isReadOnlyCheckbox(element)) {
      NativeInline.Checkbox(checked = element.hasAttr("checked"))
    } else {
      NativeInline.AsWritten(element.outerHtml())
    }
    name == "a" -> collectStyledInline(element, linkStyle(element), target, blockOut, flush)
    name == "font" -> collectStyledInline(element, fontStyle(element), target, blockOut, flush)
    name in InlineTagStyles ->
      collectStyledInline(element, InlineTagStyles.getValue(name), target, blockOut, flush)
    else -> target += NativeInline.AsWritten(element.outerHtml())
  }
}

private fun linkStyle(element: Element): NativeInlineStyle {
  val safeUrl = MessageLinkUrl.parse(element.attr("href"))?.raw
  return NativeInlineStyle(linkUrl = safeUrl)
}

private fun fontStyle(element: Element): NativeInlineStyle = NativeInlineStyle(
  InlineCss(
    color = parseTextColor(element.attr("color")),
    fontSize = parseHtmlFontSize(element.attr("size"))?.let { FontSize(FontSizeStart.Parent, it) },
  ),
  fontFamily = parseFontFace(element.attr("face")),
)

private fun collectStyledInline(
  element: Element,
  tagStyle: NativeInlineStyle,
  target: MutableList<NativeInline>,
  blockOut: MutableList<NativeBlock>,
  flush: () -> Unit,
) {
  val style = tagStyle.copy(css = parseInlineCss(element.attr("style"), tagStyle.css))
  val children = mutableListOf<NativeInline>()
  element.childNodes().forEach { child ->
    collectInlineNode(child, children, blockOut) {
      if (children.isNotEmpty()) {
        target += NativeInline.Span(style, children.toList())
        children.clear()
      }
      flush()
    }
  }
  if (children.isNotEmpty()) target += NativeInline.Span(style, children)
}

private fun List<NativeInline>.trimEdge(first: Boolean): List<NativeInline> {
  if (isEmpty()) return this
  val index = if (first) 0 else lastIndex
  return toMutableList().apply { this[index] = this[index].trimEdge(first) }
}

private fun NativeInline.trimEdge(first: Boolean): NativeInline = when (this) {
  is NativeInline.Text -> NativeInline.Text(if (first) text.trimStart() else text.trimEnd())
  is NativeInline.Span -> copy(children = children.trimEdge(first))
  else -> this
}

private fun NativeInline.isEmptyText(): Boolean = when (this) {
  is NativeInline.Text -> text.isEmpty()
  is NativeInline.Span -> children.all(NativeInline::isEmptyText)
  else -> false
}
