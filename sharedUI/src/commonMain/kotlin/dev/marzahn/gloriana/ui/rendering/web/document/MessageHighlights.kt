package dev.marzahn.gloriana.ui.rendering.web.document

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode
import dev.marzahn.gloriana.ui.chats.dialogueSpans
import dev.marzahn.gloriana.ui.chats.hiddenNarrationMarks
import dev.marzahn.gloriana.ui.chats.narrationSpans
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier1Subset

internal const val NARRATION = "gl-narration"
internal const val DIALOGUE = "gl-dialogue"
internal const val AUTHORED = "gl-authored"

private const val OPAQUE_INLINE = '￼'
private const val OPENING_QUOTE = '“'
private const val CLOSING_QUOTE = '”'
private const val LINE_BREAK = '\n'
private val SourceWhitespace = Regex("""[ \t\r\n\u000C]""")
private val AuthorColorDeclaration = Regex("""(^|;)\s*color\s*:""", RegexOption.IGNORE_CASE)
private val OpaqueInlineElements = setOf("code", "input")
private val ExcludedBlocks = setOf("pre", "script", "style", "textarea", "svg", "math", "noscript", "template")

internal fun highlightMessage(document: Document) {
  for (section in document.select("details")) {
    val ancestors = section.parents()
    if (ancestors.any { it.normalName() in ExcludedBlocks || it.normalName() in OpaqueInlineElements }) continue
    val collector = FlowCollector()
    collector.walkChildren(section, section.setsTextColor() || ancestors.any { it.setsTextColor() })
    collector.flows().filter { it.hasText }.forEach(TextFlow::highlight)
  }
}

private class TextPiece(val node: TextNode, val start: Int, val authored: Boolean)

private class TextFlow {
  private val scan = StringBuilder()
  private val pieces = mutableListOf<TextPiece>()

  val hasText: Boolean get() = pieces.isNotEmpty()

  fun addToken(token: Char) {
    scan.append(token)
  }

  fun addText(node: TextNode, authored: Boolean) {
    val text = node.getWholeText()
    pieces += TextPiece(node, scan.length, authored)
    scan.append(SourceWhitespace.replace(text, " "))
  }

  fun highlight() {
    val marks = FlowMarks(scan.toString())
    pieces.forEach { piece -> marks.replace(piece) }
  }
}

private class FlowMarks(scan: String) {
  private val narration = BooleanArray(scan.length)
  private val dialogue = BooleanArray(scan.length)
  private val hidden: Set<Int>

  init {
    val narrationSpans = narrationSpans(scan)
    hidden = hiddenNarrationMarks(narrationSpans)
    for (span in narrationSpans) narration.fill(true, span.first + 1, span.last)
    for (span in dialogueSpans(scan)) dialogue.fill(true, span.first, span.last + 1)
  }

  fun replace(piece: TextPiece) {
    val original = piece.node.getWholeText()
    val runs = runsOf(original, piece.start)
    if (runs.singleOrNull()?.let { !it.styled && it.text == original } == true) return
    runs.forEach { piece.node.before(it.toNode(piece.authored)) }
    piece.node.remove()
  }

  private fun runsOf(text: String, start: Int): List<Run> {
    val runs = mutableListOf<Run>()
    val buffer = StringBuilder()
    var current = Run("", narration = false, dialogue = false)
    fun flush() {
      if (buffer.isNotEmpty()) runs += current.copy(text = buffer.toString())
      buffer.clear()
    }
    text.forEachIndexed { offset, ch ->
      val index = start + offset
      if (index in hidden) return@forEachIndexed
      if (narration[index] != current.narration || dialogue[index] != current.dialogue) {
        flush()
        current = Run("", narration[index], dialogue[index])
      }
      buffer.append(ch)
    }
    flush()
    return runs
  }
}

private data class Run(val text: String, val narration: Boolean, val dialogue: Boolean) {
  val styled: Boolean get() = narration || dialogue

  fun toNode(authored: Boolean): Node {
    if (!styled) return TextNode(text)
    val classes = listOfNotNull(
      NARRATION.takeIf { narration },
      DIALOGUE.takeIf { dialogue },
      AUTHORED.takeIf { authored },
    )
    return Element("span").attr("class", classes.joinToString(" ")).appendText(text)
  }
}

private class FlowCollector {
  private val finished = mutableListOf<TextFlow>()
  private var current = TextFlow()

  fun flows(): List<TextFlow> = finished + current

  fun walkChildren(parent: Element, authored: Boolean) {
    parent.childNodes().toList().forEach { child ->
      when (child) {
        is TextNode -> current.addText(child, authored)
        is Element -> walkElement(child, authored || child.setsTextColor())
        else -> Unit
      }
    }
  }

  private fun walkElement(element: Element, authored: Boolean) {
    val name = element.normalName()
    when {
      name == "br" -> current.addToken(LINE_BREAK)
      name in OpaqueInlineElements -> current.addToken(OPAQUE_INLINE)
      name in ExcludedBlocks || name == "summary" || name == "details" -> startNewFlow()
      name in Tier1Subset.InlineElements -> walkInline(element, name, authored)
      else -> {
        startNewFlow()
        walkChildren(element, authored)
        startNewFlow()
      }
    }
  }

  private fun walkInline(element: Element, name: String, authored: Boolean) {
    if (name == "em") {
      element.addClass(NARRATION)
      if (authored) element.addClass(AUTHORED)
    }
    val quoted = name == "q"
    if (quoted) current.addToken(OPENING_QUOTE)
    walkChildren(element, authored)
    if (quoted) current.addToken(CLOSING_QUOTE)
  }

  private fun startNewFlow() {
    finished += current
    current = TextFlow()
  }
}

private fun Element.setsTextColor(): Boolean =
  AuthorColorDeclaration.containsMatchIn(attr("style")) || (normalName() == "font" && attr("color").isNotBlank())
