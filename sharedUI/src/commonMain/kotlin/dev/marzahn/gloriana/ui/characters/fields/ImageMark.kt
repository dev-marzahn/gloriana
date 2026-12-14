package dev.marzahn.gloriana.ui.characters.fields

import dev.marzahn.gloriana.ui.rendering.tree.MessageMarkdown
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode

data class ImageMark(val range: IntRange, val url: String, val alt: String)

private val HtmlNodes = setOf(MarkdownTokenTypes.HTML_TAG, MarkdownElementTypes.HTML_BLOCK)

fun imageMarks(source: String): List<ImageMark> = buildList {
  fun visit(node: ASTNode) {
    when (node.type) {
      MarkdownElementTypes.IMAGE -> markdownImage(node, source)?.let(::add)
      in HtmlNodes -> addAll(htmlImages(node, source))
      else -> node.children.forEach(::visit)
    }
  }
  visit(MessageMarkdown.parseTree(source))
}

private fun markdownImage(image: ASTNode, source: String): ImageMark? {
  val link = image.children.firstOrNull { it.type == MarkdownElementTypes.INLINE_LINK }
  fun textOf(type: IElementType) = link?.children?.firstOrNull { it.type == type }?.getTextInNode(source)?.toString()
  val url = textOf(MarkdownElementTypes.LINK_DESTINATION)?.removeSurrounding("<", ">") ?: return null
  val alt = textOf(MarkdownElementTypes.LINK_TEXT)?.removeSurrounding("[", "]").orEmpty()
  return ImageMark(image.startOffset until image.endOffset, url, alt)
}

private fun htmlImages(node: ASTNode, source: String): List<ImageMark> {
  val tree = RenderTree.parsePositionedHtml(node.getTextInNode(source).toString())
  return tree.body.getElementsByTag("img").mapNotNull { img ->
    val span = tree.spanOf(img.sourceRange()) ?: return@mapNotNull null
    ImageMark((node.startOffset + span.start) until (node.startOffset + span.end), img.attr("src"), img.attr("alt"))
  }
}
