package dev.marzahn.gloriana.ui.chats

private const val NARRATION_MARK = '*'
private val ParagraphBreak = Regex("""\r?\n[ \t]*\r?\n""")
private val ClosingQuotes = mapOf('"' to '"', '“' to '”')

internal class MarkedText(private val text: String) {
  private val hiddenMarks by lazy { hiddenNarrationMarks(narrationSpans(text)) }

  fun unstyled(shown: IntRange): String = buildString {
    text.indices.forEach { index ->
      if (index in shown && index !in hiddenMarks) append(text[index])
    }
  }
}

internal fun hiddenNarrationMarks(narration: List<IntRange>): Set<Int> =
  narration.flatMap { listOf(it.first, it.last) }.toSet()

internal fun dialogueSpans(text: String): List<IntRange> = closedSpans(text) { start ->
  ClosingQuotes[text[start]]?.let { closing ->
    val end = text.indexOf(closing, start + 1)
    end.takeIf { it >= 0 && it < paragraphEnd(text, start) }
  }
}

internal fun narrationSpans(text: String): List<IntRange> = closedSpans(text) { start ->
  if (!isLoneMark(text, start)) return@closedSpans null
  (start + 1 until paragraphEnd(text, start)).firstOrNull { isLoneMark(text, it) }
}

private fun closedSpans(text: String, closingFor: (start: Int) -> Int?): List<IntRange> = buildList {
  var index = 0
  while (index < text.length) {
    val end = closingFor(index)
    if (end == null) {
      index++
    } else {
      add(index..end)
      index = end + 1
    }
  }
}

private fun paragraphEnd(text: String, from: Int): Int = ParagraphBreak.find(text, from)?.range?.first ?: text.length

private fun isLoneMark(text: String, index: Int): Boolean =
  text[index] == NARRATION_MARK && text.getOrNull(index - 1) != NARRATION_MARK &&
    text.getOrNull(index + 1) != NARRATION_MARK
