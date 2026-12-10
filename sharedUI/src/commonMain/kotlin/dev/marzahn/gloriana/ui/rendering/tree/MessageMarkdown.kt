package dev.marzahn.gloriana.ui.rendering.tree

import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.accept
import org.intellij.markdown.ast.acceptChildren
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.flavours.gfm.StrikeThroughDelimiterParser
import org.intellij.markdown.html.EqualDelimiterTrimmingInlineTagProvider
import org.intellij.markdown.html.GeneratingProvider
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.html.URI
import org.intellij.markdown.html.entities.EntityConverter
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.LinkMap
import org.intellij.markdown.parser.MarkdownParser
import org.intellij.markdown.parser.sequentialparsers.EmphasisLikeParser
import org.intellij.markdown.parser.sequentialparsers.SequentialParser
import org.intellij.markdown.parser.sequentialparsers.SequentialParserManager
import org.intellij.markdown.parser.sequentialparsers.impl.AutolinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.BacktickParser
import org.intellij.markdown.parser.sequentialparsers.impl.EmphStrongDelimiterParser
import org.intellij.markdown.parser.sequentialparsers.impl.ImageParser
import org.intellij.markdown.parser.sequentialparsers.impl.InlineLinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.ReferenceLinkParser

private object MessageGfmInlines : SequentialParserManager() {
  override fun getParserSequence(): List<SequentialParser> = listOf(
    AutolinkParser(listOf(MarkdownTokenTypes.AUTOLINK, GFMTokenTypes.GFM_AUTOLINK)),
    BacktickParser(),
    ImageParser(),
    InlineLinkParser(),
    ReferenceLinkParser(),
    EmphasisLikeParser(EmphStrongDelimiterParser(), StrikeThroughDelimiterParser()),
  )
}

private object ChildrenWithoutWrapper : GeneratingProvider {
  override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
    node.acceptChildren(visitor)
  }
}

private object AlertAsQuoteWithItsMarker : GeneratingProvider {
  override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
    visitor.consumeTagOpen(node, "blockquote")
    node.children.forEach { child ->
      if (child.type == GFMTokenTypes.ALERT_TITLE) {
        visitor.consumeHtml("<p>${MessageMarkdown.escapeHtml(child.getTextInNode(text))}</p>")
      } else {
        child.accept(visitor)
      }
    }
    visitor.consumeTagClose("blockquote")
  }
}

internal open class MessageMarkdownFlavour : GFMFlavourDescriptor(useSafeLinks = false) {
  override val sequentialParserManager: SequentialParserManager = MessageGfmInlines

  override fun createHtmlGeneratingProviders(linkMap: LinkMap, baseURI: URI?): Map<IElementType, GeneratingProvider> =
    super.createHtmlGeneratingProviders(linkMap, baseURI) + mapOf(
      MarkdownElementTypes.MARKDOWN_FILE to ChildrenWithoutWrapper,
      GFMElementTypes.ALERT to AlertAsQuoteWithItsMarker,
      GFMElementTypes.STRIKETHROUGH to EqualDelimiterTrimmingInlineTagProvider("del", GFMTokenTypes.TILDE),
    )
}

private val DefaultMessageFlavour = MessageMarkdownFlavour()

object MessageMarkdown {
  fun toHtml(source: String): String = toHtml(source, DefaultMessageFlavour)

  internal fun toHtml(source: String, flavour: GFMFlavourDescriptor): String =
    HtmlGenerator(source, parseTree(source, flavour), flavour).generateHtml()

  internal fun parseTree(source: String, flavour: GFMFlavourDescriptor = DefaultMessageFlavour): ASTNode {
    val text: CharSequence = source
    return MarkdownParser(flavour, assertionsEnabled = false, CancellationToken.NonCancellable)
      .buildMarkdownTreeFromString(text)
  }

  internal fun escapeHtml(text: CharSequence): String =
    EntityConverter.replaceEntities(text, processEntities = false, processEscapes = false)
}
