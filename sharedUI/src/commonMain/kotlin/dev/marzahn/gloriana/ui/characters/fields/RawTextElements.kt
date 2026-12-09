package dev.marzahn.gloriana.ui.characters.fields

import dev.marzahn.gloriana.ui.rendering.tree.MessageMarkdown
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode

internal data class RawTextElement(val open: String, val content: String, val close: String) {
  val original: String get() = open + content + close
}

internal class LiftedRawText(val source: String, val elements: Map<String, RawTextElement>)

private const val RAW_TEXT_TAGS = "script|style|textarea|title|xmp|iframe|noembed|noframes|noscript"
private val RawTextPattern = Regex("""<($RAW_TEXT_TAGS)\b[^>]*>[\s\S]*?</\1\s*>""", RegexOption.IGNORE_CASE)
private val CodeTypes =
  setOf(MarkdownElementTypes.CODE_SPAN, MarkdownElementTypes.CODE_FENCE, MarkdownElementTypes.CODE_BLOCK)

internal fun liftRawTextElements(source: String, marker: String): LiftedRawText {
  val code = codeRanges(source)
  val elements = mutableMapOf<String, RawTextElement>()
  val lifted = RawTextPattern.replace(source) { match ->
    if (code.any { match.range.first in it }) {
      match.value
    } else {
      val placeholder = "<!--$marker-${elements.size}-->"
      elements[placeholder] = match.value.toRawTextElement()
      placeholder
    }
  }
  return LiftedRawText(lifted, elements)
}

private fun String.toRawTextElement(): RawTextElement {
  val openEnd = indexOf('>') + 1
  val closeStart = lastIndexOf('<')
  return RawTextElement(substring(0, openEnd), substring(openEnd, closeStart), substring(closeStart))
}

private fun codeRanges(source: String): List<IntRange> {
  val pending = ArrayDeque<ASTNode>(listOf(MessageMarkdown.parseTree(source)))
  val ranges = mutableListOf<IntRange>()
  while (pending.isNotEmpty()) {
    val node = pending.removeLast()
    if (node.type in CodeTypes) ranges += node.startOffset until node.endOffset else pending.addAll(node.children)
  }
  return ranges
}
