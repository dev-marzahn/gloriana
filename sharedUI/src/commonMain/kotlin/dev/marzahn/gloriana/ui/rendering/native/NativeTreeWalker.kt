package dev.marzahn.gloriana.ui.rendering.native

import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier1Subset
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree

private const val MAX_IMAGE_WIDTH_DP = 1000f
private const val MAX_IMAGE_HEIGHT_DP = 320f

private val CollapsedSpaces = Regex("""[\t\r\n ]+""")
private val TextBlockRoles = mapOf(
  "p" to TextBlockRole.Paragraph,
  "h1" to TextBlockRole.Heading1,
  "h2" to TextBlockRole.Heading2,
  "h3" to TextBlockRole.Heading3,
  "h4" to TextBlockRole.Heading4,
  "h5" to TextBlockRole.Heading5,
  "h6" to TextBlockRole.Heading6,
)
private val PassthroughBlockTags = listOf("li", "summary", "caption", "thead", "tbody", "tfoot", "tr", "th", "td")
private val PassthroughHandler: (Element, BlockCss) -> List<NativeBlock> = { el, _ -> collectBlocks(el.childNodes()) }
private val BlockDispatch: Map<String, (Element, BlockCss) -> List<NativeBlock>> =
  TextBlockRoles.mapValues { (_, role) ->
    { el: Element, css: BlockCss -> textBlockWithImages(el.childNodes(), role, css) }
  } + PassthroughBlockTags.associateWith { PassthroughHandler } + mapOf(
    "div" to { el, css -> listOf(NativeBlock.Container(collectBlocks(el.childNodes()), css)) },
    "blockquote" to { el, css -> listOf(NativeBlock.Quote(collectBlocks(el.childNodes()), css)) },
    "pre" to { el, css -> listOf(NativeBlock.Preformatted(preformattedText(el), css)) },
    "hr" to { _, css -> listOf(NativeBlock.Rule(css)) },
    "ul" to { el, css -> listOf(listBlock(el, ordered = false, css = css)) },
    "ol" to { el, css -> listOf(listBlock(el, ordered = true, css = css)) },
    "table" to { el, css -> listOf(tableBlock(el, css)) },
    "details" to { el, css -> listOf(detailsBlock(el, css)) },
    "img" to { el, css -> listOf(imageBlock(el, css)) },
  )

fun walkNativeTree(tree: RenderTree): List<NativeBlock> = collectBlocks(tree.freshBody().childNodes())

internal fun collectBlocks(nodes: List<Node>): List<NativeBlock> =
  textBlockWithImages(nodes, TextBlockRole.Paragraph, BlockCss.Empty)

internal fun blockFor(element: Element): List<NativeBlock> {
  val css = parseBlockCss(element.attr("style"), element.attr("align").ifBlank { null })
  return BlockDispatch.getValue(element.normalName()).invoke(element, css)
}

internal fun textBlockWithImages(
  nodes: List<Node>,
  role: TextBlockRole,
  css: BlockCss,
): List<NativeBlock> {
  val blocks = mutableListOf<NativeBlock>()
  val pending = mutableListOf<NativeInline>()

  fun flush() {
    val trimmed = pending.trimmed()
    if (trimmed.isNotEmpty()) blocks += NativeBlock.TextBlock(trimmed, role, css)
    pending.clear()
  }

  nodes.forEach { node -> collectInlineNode(node, pending, blocks, ::flush) }
  flush()
  return blocks
}

internal fun detailsSummaryInlines(element: Element): List<NativeInline> =
  element.children().firstOrNull { it.normalName() == "summary" }
    ?.let { collectInlinesOnly(it.childNodes()) }
    .orEmpty()

private fun detailsBlock(element: Element, css: BlockCss): NativeBlock.Details {
  val summaryElement = element.children().firstOrNull { it.normalName() == "summary" }
  val summaryInlines = detailsSummaryInlines(element)
  val bodyNodes = element.childNodes().filter { it !== summaryElement }
  return NativeBlock.Details(
    summary = summaryInlines,
    openByDefault = element.hasAttr("open"),
    blocks = collectBlocks(bodyNodes),
    css = css,
  )
}

internal fun imageBlock(element: Element, css: BlockCss): NativeBlock.Image = NativeBlock.Image(
  src = element.attr("src").trim(),
  alt = element.attr("alt").trim(),
  width = parseDimensionDp(element.attr("width"), MAX_IMAGE_WIDTH_DP),
  height = parseDimensionDp(element.attr("height"), MAX_IMAGE_HEIGHT_DP),
  css = css,
)

private fun preformattedText(element: Element): String =
  element.wholeText().removePrefix("\n").trimEnd('\n', '\r')

internal fun collapseHtmlSpaces(text: String): String = CollapsedSpaces.replace(text, " ")

internal fun isKnownBlockTag(name: String): Boolean = name in BlockDispatch && name in Tier1Subset.BlockElements
