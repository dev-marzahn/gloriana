package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.characters.fields.parseCssColor

private const val MIN_FONT_FACTOR = 0.5f
private const val MAX_FONT_FACTOR = 3f
private const val SMALLER_FACTOR = 0.85f
private const val LARGER_FACTOR = 1.15f
private const val PERCENT_DIVISOR = 100f
private const val MIN_NUMERIC_WEIGHT = 100
private const val MAX_NUMERIC_WEIGHT = 900
private const val HTML_DEFAULT_FONT_SIZE = 3

private val Whitespace = Regex("""\s+""")
private val PercentPattern = Regex("""^(\d+(?:\.\d+)?|\.\d+)%$""")
private val EmPattern = Regex("""^(\d+(?:\.\d+)?|\.\d+)(?:em|rem)$""", RegexOption.IGNORE_CASE)
private val HtmlFontSizes = mapOf(
  1 to 0.63f,
  2 to 0.82f,
  3 to 1.0f,
  4 to 1.13f,
  5 to 1.5f,
  6 to 2.0f,
  7 to 3.0f,
)
private val MonoKeywords = listOf("mono", "courier", "consolas")
private val SerifKeywords = listOf("georgia", "times")
private val SansKeywords = listOf("sans", "arial", "helvetica")

internal fun parseColor(value: String): Color? =
  parseCssColor(value)?.let { Color(it.toInt()) }

internal fun parseTextAlign(value: String?): TextAlign? = when (value?.trim()?.lowercase()) {
  "left", "start" -> TextAlign.Start
  "right", "end" -> TextAlign.End
  "center" -> TextAlign.Center
  "justify" -> TextAlign.Justify
  else -> null
}

internal fun parseFontFace(face: String?): FontFamily? {
  val first = face?.split(',')?.firstOrNull()?.trim()?.trim('"', '\'')?.lowercase().orEmpty()
  return when {
    first.isEmpty() -> null
    MonoKeywords.any(first::contains) -> FontFamily.Monospace
    SansKeywords.any(first::contains) -> FontFamily.SansSerif
    first.contains("serif") || SerifKeywords.any(first::contains) -> FontFamily.Serif
    first.contains("cursive") -> FontFamily.Cursive
    else -> null
  }
}

internal fun parseHtmlFontSize(size: String?): Float? {
  val trimmed = size?.trim().orEmpty()
  val level = when {
    trimmed.isEmpty() -> null
    trimmed.startsWith('+') -> trimmed.drop(1).toIntOrNull()?.let { HTML_DEFAULT_FONT_SIZE + it }
    trimmed.startsWith('-') -> trimmed.drop(1).toIntOrNull()?.let { HTML_DEFAULT_FONT_SIZE - it }
    else -> trimmed.toIntOrNull()
  }
  return level?.let { HtmlFontSizes[it.coerceIn(1, HtmlFontSizes.size)] }
}

internal fun parseDimensionDp(value: String?, max: Float): Dp? {
  val number = value?.trim()?.removeSuffix("px")?.removeSuffix("PX")?.toFloatOrNull()
  return number?.takeIf { it > 0f }?.coerceAtMost(max)?.dp
}

internal fun parseFontWeight(value: String): FontWeight? = when (val lower = value.trim().lowercase()) {
  "bold", "bolder" -> FontWeight.Bold
  "normal", "lighter" -> FontWeight.Normal
  else -> lower.toIntOrNull()?.takeIf { it in MIN_NUMERIC_WEIGHT..MAX_NUMERIC_WEIGHT }?.let(::FontWeight)
}

internal fun parseFontStyle(value: String): FontStyle? = when (value.trim().lowercase()) {
  "italic", "oblique" -> FontStyle.Italic
  "normal" -> FontStyle.Normal
  else -> null
}

internal fun parseRelativeFontSize(value: String): Float? {
  val lower = value.trim().lowercase()
  val raw = when {
    lower == "smaller" -> SMALLER_FACTOR
    lower == "larger" -> LARGER_FACTOR
    PercentPattern.matches(lower) -> PercentPattern.matchEntire(lower)?.groupValues?.get(1)?.toFloatOrNull()
      ?.div(PERCENT_DIVISOR)
    EmPattern.matches(lower) -> EmPattern.matchEntire(lower)?.groupValues?.get(1)?.toFloatOrNull()
    else -> null
  }
  return raw?.takeIf { it > 0f }?.coerceIn(MIN_FONT_FACTOR, MAX_FONT_FACTOR)
}

internal fun applyTextDecoration(current: InlineCss, value: String): InlineCss {
  val tokens = value.trim().lowercase().split(Whitespace).toSet()
  return if ("none" in tokens) {
    current.copy(underline = false, lineThrough = false)
  } else {
    current.copy(
      underline = if ("underline" in tokens) true else current.underline,
      lineThrough = if ("line-through" in tokens) true else current.lineThrough,
    )
  }
}
