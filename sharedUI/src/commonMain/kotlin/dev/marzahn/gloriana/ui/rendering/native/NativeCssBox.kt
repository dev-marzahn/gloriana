package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val BASE_EM_DP = 16f
private const val MAX_BOX_DP = 64f
private const val MAX_BORDER_DP = 8f
private const val THIN_BORDER_DP = 1f
private const val MEDIUM_BORDER_DP = 2f
private const val THICK_BORDER_DP = 4f
private const val ONE_EDGE = 1
private const val TWO_EDGES = 2
private const val THREE_EDGES = 3
private const val FOUR_EDGES = 4
private const val LAST_EDGE_INDEX = 3

private val Whitespace = Regex("""\s+""")
private val LengthPattern = Regex("""^(\d+(?:\.\d+)?|\.\d+)(px|dp|em|rem)?$""", RegexOption.IGNORE_CASE)
private val BorderStyles = setOf("solid", "dashed", "dotted", "double", "groove", "ridge", "inset", "outset")

internal fun parseBoxLength(token: String): Dp? = parseLength(token, MAX_BOX_DP)

internal fun parseEdges(value: String): CssEdges? {
  val tokens = value.trim().split(Whitespace).filter(String::isNotEmpty)
  val parsed = tokens.takeIf { it.size in ONE_EDGE..FOUR_EDGES }?.mapNotNull { parseLength(it, MAX_BOX_DP) }
  return if (parsed == null || parsed.size != tokens.size) {
    null
  } else {
    when (parsed.size) {
      ONE_EDGE -> CssEdges(parsed[0], parsed[0], parsed[0], parsed[0])
      TWO_EDGES -> CssEdges(parsed[0], parsed[1], parsed[0], parsed[1])
      THREE_EDGES -> CssEdges(parsed[0], parsed[1], parsed[2], parsed[1])
      else -> CssEdges(parsed[0], parsed[1], parsed[2], parsed[LAST_EDGE_INDEX])
    }
  }
}

private val BorderKeywordWidths = mapOf(
  "thin" to THIN_BORDER_DP.dp,
  "medium" to MEDIUM_BORDER_DP.dp,
  "thick" to THICK_BORDER_DP.dp,
)

internal fun parseBorder(value: String): CssBorder? {
  val trimmed = value.trim()
  val tokens = splitBorderTokens(trimmed)
  val isNone = trimmed.equals("none", ignoreCase = true) || trimmed == "0" ||
    tokens.any { it.equals("none", ignoreCase = true) }
  return if (isNone) CssBorder(0.dp, null) else parseVisibleBorder(tokens)
}

private fun parseVisibleBorder(tokens: List<String>): CssBorder? {
  var width: Dp? = null
  var color: Color? = null
  var hasStyle = false
  tokens.forEach { token ->
    val lower = token.lowercase()
    when {
      lower in BorderStyles -> hasStyle = true
      lower in BorderKeywordWidths -> width = BorderKeywordWidths.getValue(lower)
      width == null && LengthPattern.matches(lower) -> width = parseLength(lower, MAX_BORDER_DP)
      color == null -> color = parseColor(token)
    }
  }
  val resolvedWidth = width ?: if (hasStyle) THIN_BORDER_DP.dp else null
  return resolvedWidth?.let { CssBorder(it, color) }
}

internal fun Modifier.marginOf(margin: CssEdges?): Modifier = if (margin == null) {
  this
} else {
  padding(start = margin.start, top = margin.top, end = margin.end, bottom = margin.bottom)
}

internal fun Modifier.blockBox(css: BlockCss, defaultBorderColor: Color): Modifier {
  val shape = css.borderRadius?.let(::RoundedCornerShape) ?: RectangleShape
  val withMargin = marginOf(css.margin)
  val withBg = css.inline.background?.let { withMargin.background(it, shape) } ?: withMargin
  val withBorder = css.border?.takeIf { it.width > 0.dp }?.let {
    withBg.border(it.width, it.color ?: defaultBorderColor, shape)
  } ?: withBg
  val pad = css.padding
  return if (pad == null) withBorder else withBorder.padding(pad.start, pad.top, pad.end, pad.bottom)
}

private fun parseLength(token: String, maxDp: Float): Dp? {
  val match = LengthPattern.matchEntire(token.trim())
  val number = match?.groupValues?.get(1)?.toFloatOrNull()
  val unit = match?.groupValues?.get(2)?.lowercase()
  val px = when {
    number == null -> null
    unit == "" || unit == "px" || unit == "dp" -> number
    unit == "em" || unit == "rem" -> number * BASE_EM_DP
    else -> null
  }
  return px?.coerceIn(0f, maxDp)?.dp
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
