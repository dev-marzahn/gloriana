package dev.marzahn.gloriana.ui.characters.fields

import dev.marzahn.gloriana.ui.rendering.tree.MessageMarkdown
import dev.marzahn.gloriana.ui.rendering.tree.MessageMarkdownFlavour
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.LeafASTNode
import org.intellij.markdown.ast.accept
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.html.GeneratingProvider
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.html.TrimmingInlineHolderProvider
import org.intellij.markdown.html.URI
import org.intellij.markdown.parser.LinkMap

private val TableLines = setOf(GFMElementTypes.HEADER, GFMElementTypes.ROW, GFMTokenTypes.TABLE_SEPARATOR)

internal enum class BlockEndTagRole {
  Stray,
  ClosesOuterBlock,
}

internal class BlockEndTagScanner(private val text: String) {
  private val documentOpen = mutableMapOf<String, Int>()
  private val paragraphOpen = mutableMapOf<String, Int>()
  private val roles = mutableMapOf<ASTNode, BlockEndTagRole>()
  var visitedNodes: Int = 0
    private set

  fun scan(root: ASTNode): Map<ASTNode, BlockEndTagRole> {
    val stack = ArrayDeque<ASTNode>()
    stack.addLast(root)
    while (stack.isNotEmpty()) {
      val node = stack.removeLast()
      visitedNodes++
      when (node.type) {
        MarkdownElementTypes.HTML_BLOCK -> recordBlockTags(node)
        MarkdownTokenTypes.HTML_TAG -> recordInlineTag(node)
        MarkdownElementTypes.PARAGRAPH -> {
          paragraphOpen.clear()
          pushChildrenReversed(node, stack)
        }
        else -> pushChildrenReversed(node, stack)
      }
    }
    return roles
  }

  private fun pushChildrenReversed(node: ASTNode, stack: ArrayDeque<ASTNode>) {
    val children = node.children
    for (index in children.lastIndex downTo 0) {
      stack.addLast(children[index])
    }
  }

  private fun recordBlockTags(node: ASTNode) {
    findHtmlTags(node.getTextInNode(text)).forEach { tag ->
      if (isTrackedBlockTag(tag)) adjust(documentOpen, tag.name, if (tag.isEnd) -1 else 1)
    }
  }

  private fun recordInlineTag(node: ASTNode) {
    val tag = parseHtmlTag(node.getTextInNode(text)) ?: return
    if (tag.name !in BlockTags || tag.isSelfClosing) return
    val insideParagraph = hasParagraphAncestor(node)
    if (tag.isEnd) {
      recordEndTag(node, tag.name, insideParagraph)
    } else if (tag.name !in VoidTags) {
      adjust(documentOpen, tag.name, 1)
      if (insideParagraph) adjust(paragraphOpen, tag.name, 1)
    }
  }

  private fun recordEndTag(node: ASTNode, name: String, insideParagraph: Boolean) {
    val openInDocument = documentOpen[name] ?: 0
    val openInParagraph = if (insideParagraph) paragraphOpen[name] ?: 0 else 0
    val directParagraphChild = node.parent?.type == MarkdownElementTypes.PARAGRAPH
    when {
      openInDocument <= 0 -> roles[node] = BlockEndTagRole.Stray
      directParagraphChild && openInParagraph <= 0 -> {
        roles[node] = BlockEndTagRole.ClosesOuterBlock
        adjust(documentOpen, name, -1)
      }
      else -> {
        adjust(documentOpen, name, -1)
        if (insideParagraph) adjust(paragraphOpen, name, -1)
      }
    }
  }

  private fun isTrackedBlockTag(tag: HtmlTag): Boolean =
    tag.name in BlockTags && !tag.isSelfClosing && tag.name !in VoidTags

  private fun adjust(counts: MutableMap<String, Int>, name: String, delta: Int) {
    counts[name] = maxOf(0, (counts[name] ?: 0) + delta)
  }

  private fun hasParagraphAncestor(node: ASTNode): Boolean =
    generateSequence(node.parent) { it.parent }.any { it.type == MarkdownElementTypes.PARAGRAPH }
}

private class TableAsWritten(private val marker: String) : GeneratingProvider {
  override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
    val lines = node.children.filter { it.type in TableLines }.joinToString("\n") { it.getTextInNode(text).trim() }
    visitor.consumeTagOpen(node, "pre", marker)
    visitor.consumeHtml(MessageMarkdown.escapeHtml(lines))
    visitor.consumeTagClose("pre")
  }
}

private class ParagraphWithOuterBlockCloses(
  private val roles: Map<ASTNode, BlockEndTagRole>,
) : TrimmingInlineHolderProvider() {
  override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
    var open = false
    childrenToRender(node).forEach { child ->
      if (roles[child] == BlockEndTagRole.ClosesOuterBlock) {
        if (open) {
          visitor.consumeTagClose("p")
          open = false
        }
        visitor.consumeHtml(child.getTextInNode(text))
      } else {
        if (!open && child.getTextInNode(text).isNotBlank()) {
          visitor.consumeTagOpen(node, "p")
          open = true
        }
        if (open) renderChild(visitor, child)
      }
    }
    if (open) visitor.consumeTagClose("p")
  }

  private fun renderChild(visitor: HtmlGenerator.HtmlGeneratingVisitor, child: ASTNode) {
    if (child is LeafASTNode) visitor.visitLeaf(child) else child.accept(visitor)
  }
}

private class StrayBlockEndTagAsWritten(
  private val marker: String,
  private val roles: Map<ASTNode, BlockEndTagRole>,
) : GeneratingProvider {
  override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
    val raw = node.getTextInNode(text).toString()
    val html = if (roles[node] == BlockEndTagRole.Stray) {
      "<span $marker>${MessageMarkdown.escapeHtml(raw)}</span>"
    } else {
      raw
    }
    visitor.consumeHtml(html)
  }
}

private object HtmlBlockAsWritten : GeneratingProvider {
  override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
    visitor.consumeHtml(node.getTextInNode(text))
  }
}

private class FieldFlavour(
  private val marker: String,
  private val roles: Map<ASTNode, BlockEndTagRole>,
) : MessageMarkdownFlavour() {
  override fun createHtmlGeneratingProviders(linkMap: LinkMap, baseURI: URI?): Map<IElementType, GeneratingProvider> =
    super.createHtmlGeneratingProviders(linkMap, baseURI) + mapOf(
      MarkdownElementTypes.HTML_BLOCK to HtmlBlockAsWritten,
      MarkdownElementTypes.PARAGRAPH to ParagraphWithOuterBlockCloses(roles),
      MarkdownTokenTypes.HTML_TAG to StrayBlockEndTagAsWritten(marker, roles),
      GFMElementTypes.TABLE to TableAsWritten(marker),
    )
}

internal fun markdownToHtml(source: String, writtenMarker: String): String {
  val tree = MessageMarkdown.parseTree(source)
  val roles = BlockEndTagScanner(source).scan(tree)
  return HtmlGenerator(source, tree, FieldFlavour(writtenMarker, roles)).generateHtml()
}
