package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.rendering.pipeline.CssDeclaration
import dev.marzahn.gloriana.ui.rendering.pipeline.CssDeclarations

private const val BASE_EM_DP = 16f
private const val MAX_BOX_DP = 64f
private const val MAX_BORDER_DP = 8f
private const val THIN_BORDER_DP = 1f
private const val MEDIUM_BORDER_DP = 2f
private const val THICK_BORDER_DP = 4f
private const val EDGES = 4
private const val NO_BORDER = "none"

private val Whitespace = Regex("""\s+""")
private val LengthPattern = Regex("""([0-9]+(?:\.[0-9]+)?|\.[0-9]+)(px|dp|em|rem)?""", RegexOption.IGNORE_CASE)
private val FontRelativeUnits = setOf("em", "rem")
private val BorderStyles =
  setOf(NO_BORDER, "solid", "dashed", "dotted", "double", "groove", "ridge", "inset", "outset")
private val BorderKeywordWidths = mapOf(
  "thin" to THIN_BORDER_DP.dp,
  "medium" to MEDIUM_BORDER_DP.dp,
  "thick" to THICK_BORDER_DP.dp,
)

private val BoxProperties: CssProperties<BlockCss> = mapOf(
  "padding" to CssProperty(::parseEdges) { copy(padding = it) },
  "margin" to CssProperty(::parseEdges) { copy(margin = it) },
  "border" to CssProperty(::parseBorder) { copy(border = it) },
  "border-radius" to CssProperty(::parseBoxLength) { copy(borderRadius = it) },
)

data class CssEdges(
  val top: Dp,
  val end: Dp,
  val bottom: Dp,
  val start: Dp,
)

data class CssBorder(
  val width: Dp,
  val color: Color?,
)

data class BlockCss(
  val inline: InlineCss = InlineCss.Empty,
  val padding: CssEdges? = null,
  val margin: CssEdges? = null,
  val border: CssBorder? = null,
  val borderRadius: Dp? = null,
) {
  companion object {
    val Empty = BlockCss()
  }
}

internal fun parseBlockCss(style: String, alignAttribute: String? = null): BlockCss {
  val fromAttributes = BlockCss(InlineCss(textAlign = alignAttribute?.let(::parseTextAlign)))
  return CssDeclarations.parse(style).orEmpty().fold(fromAttributes) { css, declaration ->
    css.with(declaration) ?: css
  }
}

internal fun BlockCss.with(declaration: CssDeclaration): BlockCss? =
  inline.with(declaration)?.let { copy(inline = it) } ?: BoxProperties.applyTo(this, declaration)

private fun parseBoxLength(token: String): Dp? = parseLength(token, MAX_BOX_DP)

private fun parseEdges(value: String): CssEdges? {
  val tokens = value.split(Whitespace)
  val parsed = tokens.mapNotNull(::parseBoxLength)
  return parsed.takeIf { it.size == tokens.size && it.size <= EDGES }?.let {
    val top = it.first()
    val end = it.getOrElse(1) { top }
    CssEdges(top = top, end = end, bottom = it.getOrElse(2) { top }, start = it.getOrElse(EDGES - 1) { end })
  }
}

private fun parseBorder(value: String): CssBorder? {
  val tokens = splitBorderTokens(value)
  val widths = tokens.mapNotNull(::parseBorderWidth)
  val styles = tokens.map(String::lowercase).filter(BorderStyles::contains)
  val colors = tokens.mapNotNull(::parseColor)
  val parts = listOf(widths, styles, colors)
  val understood = parts.sumOf { it.size } == tokens.size && parts.all { it.size <= 1 }
  return when {
    !understood || (widths.isEmpty() && styles.isEmpty()) -> null
    NO_BORDER in styles -> CssBorder(0.dp, null)
    else -> CssBorder(widths.firstOrNull() ?: THIN_BORDER_DP.dp, colors.firstOrNull())
  }
}

private fun parseBorderWidth(token: String): Dp? =
  BorderKeywordWidths[token.lowercase()] ?: parseLength(token, MAX_BORDER_DP)

private fun parseLength(token: String, maxDp: Float): Dp? =
  LengthPattern.matchEntire(token)?.destructured?.let { (amount, unit) ->
    val dpPerUnit = if (unit.lowercase() in FontRelativeUnits) BASE_EM_DP else 1f
    (amount.toFloat() * dpPerUnit).coerceAtMost(maxDp).dp
  }

private fun splitBorderTokens(value: String): List<String> {
  val tokens = mutableListOf<String>()
  val current = StringBuilder()
  var depth = 0
  value.forEach { ch ->
    when {
      ch == '(' -> {
        depth++
        current.append(ch)
      }
      ch == ')' -> {
        depth = (depth - 1).coerceAtLeast(0)
        current.append(ch)
      }
      ch.isWhitespace() && depth == 0 -> {
        if (current.isNotEmpty()) {
          tokens += current.toString()
          current.clear()
        }
      }
      else -> current.append(ch)
    }
  }
  if (current.isNotEmpty()) tokens += current.toString()
  return tokens
}
