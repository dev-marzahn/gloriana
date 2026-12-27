package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import dev.marzahn.gloriana.ui.rendering.pipeline.CssDeclaration
import dev.marzahn.gloriana.ui.rendering.pipeline.CssDeclarations

private const val MIN_FONT_FACTOR = 0.5f
private const val MAX_FONT_FACTOR = 3f
private const val SMALLER_FACTOR = 0.85f
private const val LARGER_FACTOR = 1.15f
private const val PERCENT_DIVISOR = 100f
private const val MIN_NUMERIC_WEIGHT = 100
private const val MAX_NUMERIC_WEIGHT = 900
private const val DEFAULT_DECORATION_STYLE = "solid"

private val Whitespace = Regex("""\s+""")
private val RelativeSize = Regex("""([0-9]+(?:\.[0-9]+)?|\.[0-9]+)(%|em|rem)""")
private val DecorationLines = mapOf(
  "underline" to TextDecoration.Underline,
  "line-through" to TextDecoration.LineThrough,
)

private val TextProperties: CssProperties<InlineCss> = mapOf(
  "color" to CssProperty(::parseColor) { copy(color = it) },
  "background-color" to CssProperty(::parseBackground) { copy(background = it?.takeIf { paint -> paint.alpha > 0f }) },
  "font-weight" to CssProperty(::parseFontWeight, initial = FontWeight.Normal) { copy(fontWeight = it) },
  "font-style" to CssProperty(::parseFontStyle, initial = FontStyle.Normal) { copy(fontStyle = it) },
  "font-size" to CssProperty(
    ::parseRelativeFontSize,
    initial = FontSize(FontSizeStart.Message),
    inherit = FontSize(FontSizeStart.Parent),
  ) { copy(fontSize = it) },
  "text-align" to CssProperty(::parseTextAlign, initial = TextAlign.Start) { copy(textAlign = it) },
  "text-decoration" to CssProperty(
    ::parseTextDecoration,
    initial = TextDecoration.None,
    unset = TextDecoration.None,
  ) { copy(textDecoration = it) },
)

enum class FontSizeStart { Element, Parent, Message }

data class FontSize(val start: FontSizeStart, val factor: Float = 1f)

data class InlineCss(
  val color: Color? = null,
  val background: Color? = null,
  val fontWeight: FontWeight? = null,
  val fontStyle: FontStyle? = null,
  val fontSize: FontSize? = null,
  val textDecoration: TextDecoration? = null,
  val textAlign: TextAlign? = null,
) {
  companion object {
    val Empty = InlineCss()
  }
}

internal fun parseInlineCss(style: String, tagStyles: InlineCss): InlineCss =
  CssDeclarations.parse(style).orEmpty().fold(tagStyles) { css, declaration -> css.with(declaration) ?: css }

internal fun InlineCss.with(declaration: CssDeclaration): InlineCss? = TextProperties.applyTo(this, declaration)

internal fun TextStyle.startingFontSize(css: InlineCss, message: TextUnit, parent: TextStyle): TextStyle =
  when (css.fontSize?.start) {
    null, FontSizeStart.Element -> this
    FontSizeStart.Parent -> copy(fontSize = parent.fontSize)
    FontSizeStart.Message -> copy(fontSize = message)
  }

internal fun TextStyle.styledBy(css: InlineCss): TextStyle = copy(
  fontWeight = css.fontWeight ?: fontWeight,
  fontStyle = css.fontStyle ?: fontStyle,
  fontSize = css.fontSize?.let { fontSize * it.factor } ?: fontSize,
  textDecoration = css.textDecoration ?: textDecoration,
)

internal fun parseTextAlign(value: String): TextAlign? = when (value.trim().lowercase()) {
  "left", "start" -> TextAlign.Start
  "right", "end" -> TextAlign.End
  "center" -> TextAlign.Center
  "justify" -> TextAlign.Justify
  else -> null
}

private fun parseBackground(value: String): Color? =
  if (value.equals("transparent", ignoreCase = true)) Color.Transparent else parseColor(value)

private fun parseFontWeight(value: String): FontWeight? = when (val lower = value.lowercase()) {
  "bold", "bolder" -> FontWeight.Bold
  "normal", "lighter" -> FontWeight.Normal
  else -> lower.toIntOrNull()?.takeIf { it in MIN_NUMERIC_WEIGHT..MAX_NUMERIC_WEIGHT }?.let(::FontWeight)
}

private fun parseFontStyle(value: String): FontStyle? = when (value.lowercase()) {
  "italic", "oblique" -> FontStyle.Italic
  "normal" -> FontStyle.Normal
  else -> null
}

private fun parseRelativeFontSize(value: String): FontSize? {
  val factor = when (val lower = value.lowercase()) {
    "smaller" -> SMALLER_FACTOR
    "larger" -> LARGER_FACTOR
    else -> RelativeSize.matchEntire(lower)?.destructured?.let { (amount, unit) ->
      if (unit == "%") amount.toFloat() / PERCENT_DIVISOR else amount.toFloat()
    }
  }
  return factor?.takeIf { it > 0f }?.coerceIn(MIN_FONT_FACTOR, MAX_FONT_FACTOR)
    ?.let { FontSize(FontSizeStart.Element, it) }
}

private fun parseTextDecoration(value: String): TextDecoration? {
  val tokens = value.lowercase().split(Whitespace)
  val lines = tokens.mapNotNull(DecorationLines::get)
  val understood = tokens.all { it in DecorationLines || it == DEFAULT_DECORATION_STYLE }
  return when {
    tokens == listOf("none") -> TextDecoration.None
    understood && lines.isNotEmpty() -> TextDecoration.combine(lines)
    else -> null
  }
}
