package dev.marzahn.gloriana.ui.characters.fields

import dev.marzahn.gloriana.ui.rendering.tree.MessageMarkdown
import dev.marzahn.gloriana.ui.rendering.tree.MessageMarkdownFlavour
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.html.GeneratingProvider
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.html.URI
import org.intellij.markdown.parser.LinkMap

private val TableLines = setOf(GFMElementTypes.HEADER, GFMElementTypes.ROW, GFMTokenTypes.TABLE_SEPARATOR)

private class TableAsWritten(private val marker: String) : GeneratingProvider {
  override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
    val lines = node.children.filter { it.type in TableLines }.joinToString("\n") { it.getTextInNode(text).trim() }
    visitor.consumeTagOpen(node, "pre", marker)
    visitor.consumeHtml(MessageMarkdown.escapeHtml(lines))
    visitor.consumeTagClose("pre")
  }
}

private val InlineTag = Regex("""<(/?)\s*([a-zA-Z][a-zA-Z0-9-]*)[^>]*?(/?)>""")
private const val END_SLASH = 1
private const val TAG_NAME = 2
private const val SELF_CLOSING = 3

private fun MatchResult.isEndTag(): Boolean = groupValues[END_SLASH].isNotEmpty()

private class StrayInlineEndTagAsWritten(private val marker: String) : GeneratingProvider {
  override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
    val tag = node.getTextInNode(text).toString()
    val stray = node.parent?.type != MarkdownElementTypes.HTML_BLOCK && closesNothingOpenBefore(node, text, tag)
    visitor.consumeHtml(if (stray) "<span $marker>${MessageMarkdown.escapeHtml(tag)}</span>" else tag)
  }

  private fun closesNothingOpenBefore(node: ASTNode, text: String, tag: String): Boolean {
    val endTagName = InlineTag.matchEntire(tag)?.takeIf { it.isEndTag() }?.groupValues?.get(TAG_NAME)
    return endTagName != null && endTagName.lowercase() in BlockTags && openCount(node, text, endTagName) <= 0
  }

  private fun openCount(node: ASTNode, text: String, name: String): Int =
    node.parent?.children.orEmpty().takeWhile { it !== node }
      .filter { it.type == MarkdownTokenTypes.HTML_TAG }
      .mapNotNull { InlineTag.matchEntire(it.getTextInNode(text)) }
      .filter { it.groupValues[TAG_NAME].equals(name, ignoreCase = true) && it.groupValues[SELF_CLOSING].isEmpty() }
      .sumOf { if (it.isEndTag()) -1 else 1 }
}

private class FieldFlavour(private val marker: String) : MessageMarkdownFlavour() {
  override fun createHtmlGeneratingProviders(linkMap: LinkMap, baseURI: URI?): Map<IElementType, GeneratingProvider> =
    super.createHtmlGeneratingProviders(linkMap, baseURI) + mapOf(
      MarkdownTokenTypes.HTML_TAG to StrayInlineEndTagAsWritten(marker),
      GFMElementTypes.TABLE to TableAsWritten(marker),
    )
}

internal fun markdownToHtml(source: String, writtenMarker: String): String =
  MessageMarkdown.toHtml(source, FieldFlavour(writtenMarker))
