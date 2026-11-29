package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import dev.marzahn.gloriana.ui.theme.Highlights

private const val NARRATION_MARK = '*'
private val ParagraphBreak = Regex("""\r?\n[ \t]*\r?\n""")
private val ClosingQuotes = mapOf('"' to '"', '“' to '”')

fun highlighted(text: String, highlights: Highlights, shown: IntRange = text.indices): AnnotatedString {
  val narration = narrationSpans(text)
  val dialogue = dialogueSpans(text)
  val hiddenMarks = narration.flatMap { listOf(it.first, it.last) }.toSet()
  return buildAnnotatedString {
    val shownAt = IntArray(text.length + 1)
    text.indices.forEach { index ->
      shownAt[index] = length
      if (index in shown && index !in hiddenMarks) append(text[index])
    }
    shownAt[text.length] = length
    fun style(style: SpanStyle, start: Int, end: Int) {
      if (shownAt[start] < shownAt[end]) addStyle(style, shownAt[start], shownAt[end])
    }
    val narrationStyle = SpanStyle(color = highlights.narration, fontStyle = FontStyle.Italic)
    narration.forEach { style(narrationStyle, it.first, it.last) }
    dialogue.forEach { style(SpanStyle(color = highlights.dialogue), it.first, it.last + 1) }
  }
}

private fun dialogueSpans(text: String): List<IntRange> = closedSpans(text) { start ->
  ClosingQuotes[text[start]]?.let { closing ->
    val end = text.indexOf(closing, start + 1)
    end.takeIf { it >= 0 && it < paragraphEnd(text, start) }
  }
}

private fun narrationSpans(text: String): List<IntRange> = closedSpans(text) { start ->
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
