package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

internal fun highlightedMatch(text: String, query: String, accentColor: Color): AnnotatedString =
  markedMatch(text, query, SpanStyle(color = accentColor, fontWeight = FontWeight.SemiBold))

internal fun markedMatch(text: String, query: String, mark: SpanStyle): AnnotatedString {
  val needle = query.trim()
  val start = if (needle.isEmpty()) -1 else text.indexOf(needle, ignoreCase = true)
  return if (start < 0) {
    AnnotatedString(text)
  } else {
    buildAnnotatedString {
      append(text.substring(0, start))
      withStyle(mark) {
        append(text.substring(start, start + needle.length))
      }
      append(text.substring(start + needle.length))
    }
  }
}
