package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.characters.fields.CssColor
import dev.marzahn.gloriana.ui.characters.fields.parseCssColor

private const val HTML_DEFAULT_FONT_SIZE = 3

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

internal fun parseColor(value: String): Color? = (parseCssColor(value) as? CssColor.Fixed)?.color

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
