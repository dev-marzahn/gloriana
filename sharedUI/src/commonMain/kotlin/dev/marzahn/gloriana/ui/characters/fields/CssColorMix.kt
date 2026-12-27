package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.ui.graphics.Color
import dev.marzahn.gloriana.ui.rendering.css.splitOutsideBrackets

private const val PERCENT = 100f
private const val HALF = 0.5f
private const val MIX_SPACE = "in srgb"

private val MixShare = Regex("""^($CSS_NUMBER)%\s+|\s+($CSS_NUMBER)%$""")

internal fun parseColorMix(arguments: String): CssColor? {
  val written = splitOutsideBrackets(arguments) { it == ',' }
  val parts = written.drop(1).takeIf { it.size == 2 && written.first() == MIX_SPACE }.orEmpty()
  val colors = parts.mapNotNull { parseCssColor(it.replaceFirst(MixShare, "")) }
  val writtenShares = parts.map(::mixShare)
  val shares = writtenShares.mapIndexed { index, share -> share ?: (1f - (writtenShares[1 - index] ?: HALF)) }
  val understood = colors.size == 2 && shares.all { it in 0f..1f } && shares.sum() > 0f
  return if (understood) mixed(colors.first(), colors.last(), shares.first(), shares.last()) else null
}

private fun mixShare(part: String): Float? =
  MixShare.find(part)?.groupValues?.drop(1)?.first(String::isNotEmpty)?.let { it.toFloat() / PERCENT }

private fun mixed(first: CssColor, second: CssColor, firstShare: Float, secondShare: Float): CssColor =
  if (first is CssColor.Fixed && second is CssColor.Fixed) {
    CssColor.Fixed(mix(first.color, second.color, firstShare, secondShare))
  } else {
    CssColor.Mixed(first, second, firstShare, secondShare)
  }

internal fun mix(first: Color, second: Color, firstShare: Float, secondShare: Float): Color {
  val total = firstShare + secondShare
  val firstWeight = first.alpha * firstShare / total
  val secondWeight = second.alpha * secondShare / total
  val alpha = firstWeight + secondWeight
  if (alpha == 0f) return Color.Transparent
  fun channel(read: Color.() -> Float) =
    ((first.read() * firstWeight + second.read() * secondWeight) / alpha).coerceIn(0f, 1f)
  return Color(channel { red }, channel { green }, channel { blue }, alpha * total.coerceAtMost(1f))
}
