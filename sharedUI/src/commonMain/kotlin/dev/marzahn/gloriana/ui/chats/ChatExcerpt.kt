package dev.marzahn.gloriana.ui.chats

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode
import com.fleeksoft.ksoup.parser.Parser

internal const val EXCERPT_GRAPHEME_CLUSTERS = 200

private const val CLUSTERS_PER_GAP = 1
private const val CLUSTERS_PER_IMAGE = 1
private val EjsTagPattern = Regex("<%.*?%>", RegexOption.DOT_MATCHES_ALL)
private val NonTextElements = setOf("script", "style", "noscript", "template")

private sealed interface WalkStep {
  data class Visit(val node: Node) : WalkStep

  data object Space : WalkStep
}

sealed interface ExcerptPart {
  data class Words(val text: String) : ExcerptPart

  data object Image : ExcerptPart
}

internal data class GraphemeCut(val text: String, val clusters: Int)

internal expect fun firstGraphemeClusters(text: String, count: Int): GraphemeCut

internal fun excerptOf(text: String): List<ExcerptPart> {
  val withoutEjs = text.replace(EjsTagPattern, "")
  val document = Document.createShell("")
  Parser.htmlParser().parseFragmentInput(withoutEjs, document.body(), "").forEach(document.body()::appendChild)
  return cutToClusters(extractHtmlParts(document.body()), EXCERPT_GRAPHEME_CLUSTERS)
}

private fun extractHtmlParts(root: Element): List<ExcerptPart> {
  val parts = mutableListOf<ExcerptPart>()
  val buffer = StringBuilder()
  val stack = ArrayDeque<WalkStep>()
  pushChildrenReversed(root, stack)

  fun flushBuffer() {
    if (buffer.isEmpty()) return
    parts += splitExcerptParts(buffer.toString())
    buffer.clear()
  }

  while (stack.isNotEmpty()) {
    when (val step = stack.removeLast()) {
      WalkStep.Space -> buffer.append(' ')
      is WalkStep.Visit -> visitNode(step.node, buffer, stack) {
        flushBuffer()
        parts += ExcerptPart.Image
      }
    }
  }
  flushBuffer()
  return parts
}

private fun visitNode(
  node: Node,
  buffer: StringBuilder,
  stack: ArrayDeque<WalkStep>,
  onImage: () -> Unit,
) {
  when (node) {
    is TextNode -> buffer.append(node.getWholeText())
    is Element -> {
      val tag = node.normalName()
      when {
        tag in NonTextElements -> Unit
        tag == "img" -> onImage()
        tag == "br" -> buffer.append(' ')
        else -> {
          val block = node.isBlock()
          if (block) {
            buffer.append(' ')
            stack.addLast(WalkStep.Space)
          }
          pushChildrenReversed(node, stack)
        }
      }
    }
  }
}

private fun pushChildrenReversed(parent: Element, stack: ArrayDeque<WalkStep>) {
  val children = parent.childNodes()
  for (index in children.lastIndex downTo 0) {
    stack.addLast(WalkStep.Visit(children[index]))
  }
}

private fun splitExcerptParts(text: String): List<ExcerptPart> = splitMessage(text).read(
  words = { words -> foldedWhiteSpace(words).takeIf { it.isNotEmpty() }?.let(ExcerptPart::Words) },
  image = { ExcerptPart.Image },
).filterNotNull()

private fun cutToClusters(parts: List<ExcerptPart>, clusters: Int): List<ExcerptPart> = buildList {
  var left = clusters
  for (part in parts) {
    if (isNotEmpty()) left -= CLUSTERS_PER_GAP
    if (left <= 0) break
    val (kept, used) = part.cutTo(left)
    add(kept)
    left -= used
  }
}

private fun ExcerptPart.cutTo(clusters: Int): Pair<ExcerptPart, Int> = when (this) {
  ExcerptPart.Image -> this to CLUSTERS_PER_IMAGE
  is ExcerptPart.Words -> firstGraphemeClusters(text, clusters).let { ExcerptPart.Words(it.text) to it.clusters }
}

private fun foldedWhiteSpace(text: String): String = buildString {
  var gap = false
  text.forEach { char ->
    if (char.isWhitespace()) {
      gap = isNotEmpty()
    } else {
      if (gap) append(' ')
      gap = false
      append(char)
    }
  }
}
