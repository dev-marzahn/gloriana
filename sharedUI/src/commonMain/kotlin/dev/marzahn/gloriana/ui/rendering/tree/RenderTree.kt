package dev.marzahn.gloriana.ui.rendering.tree

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.Range
import com.fleeksoft.ksoup.nodes.TextNode
import com.fleeksoft.ksoup.parser.ParseSettings
import com.fleeksoft.ksoup.parser.Parser

private val HighlightExcludedElements = setOf("code", "pre", "script", "style")

enum class ParseFailureReason {
  NestingTooDeep,
  Malformed,
}

sealed interface RenderTreeResult {
  data class Parsed(val tree: RenderTree) : RenderTreeResult

  data class Failed(val reason: ParseFailureReason) : RenderTreeResult
}

data class SourceSpan(val start: Int, val end: Int)

data class PositionedRenderTree(
  val html: String,
  val document: Document,
) {
  val body: Element get() = document.body()

  fun spanOf(range: Range): SourceSpan? {
    if (!range.isTracked()) return null
    val start = range.startPos().coerceIn(0, html.length)
    val end = range.endPos().coerceIn(start, html.length)
    return SourceSpan(start, end)
  }

  fun slice(range: Range): String = spanOf(range)?.let { html.substring(it.start, it.end) }.orEmpty()
}

data class RenderTree(
  val html: String,
) {
  val containsScript: Boolean by lazy { ScriptMarkup.appearsIn(freshBody()) }

  fun freshBody(): Element = freshDocument().body()

  fun freshDocument(): Document = parseFragment(html, Parser.htmlParser())

  fun textNodesOutsideCode(): List<TextNode> {
    val collected = mutableListOf<TextNode>()
    val stack = ArrayDeque<Node>()
    pushChildrenReversed(freshBody(), stack)
    while (stack.isNotEmpty()) {
      when (val current = stack.removeLast()) {
        is TextNode -> collected += current
        is Element -> if (current.normalName() !in HighlightExcludedElements) {
          pushChildrenReversed(current, stack)
        }
      }
    }
    return collected
  }

  companion object {
    @Suppress("TooGenericExceptionCaught")
    fun parseMarkdown(source: String): RenderTreeResult = when {
      markdownNesting(source) > MAX_NESTING -> RenderTreeResult.Failed(ParseFailureReason.NestingTooDeep)
      else -> try {
        parseHtml(MessageMarkdown.toHtml(source))
      } catch (_: Exception) {
        RenderTreeResult.Failed(ParseFailureReason.Malformed)
      }
    }

    @Suppress("TooGenericExceptionCaught")
    fun parseHtml(html: String): RenderTreeResult {
      val document = try {
        parseFragment(html, Parser.htmlParser())
      } catch (_: Exception) {
        return RenderTreeResult.Failed(ParseFailureReason.Malformed)
      }
      return if (exceedsElementDepth(document.body(), MAX_NESTING)) {
        RenderTreeResult.Failed(ParseFailureReason.NestingTooDeep)
      } else {
        RenderTreeResult.Parsed(RenderTree(html = html))
      }
    }

    fun parsePositionedHtml(html: String): PositionedRenderTree {
      val parser = Parser.xmlParser().settings(ParseSettings.htmlDefault).setTrackPosition(true)
      return PositionedRenderTree(html = html, document = parseFragment(html, parser))
    }
  }
}

private fun parseFragment(html: String, parser: Parser): Document {
  val document = Document.createShell("")
  val nodes = parser.parseFragmentInput(html, document.body(), "")
  nodes.forEach { document.body().appendChild(it) }
  return document
}

private fun exceedsElementDepth(root: Element, limit: Int): Boolean {
  val stack = ArrayDeque<Pair<Element, Int>>()
  root.children().forEach { child -> stack.addLast(child to 1) }
  while (stack.isNotEmpty()) {
    val (element, depth) = stack.removeLast()
    if (depth > limit) return true
    element.children().forEach { child -> stack.addLast(child to depth + 1) }
  }
  return false
}

private fun pushChildrenReversed(parent: Node, stack: ArrayDeque<Node>) {
  val children = parent.childNodes()
  for (index in children.lastIndex downTo 0) {
    stack.addLast(children[index])
  }
}
