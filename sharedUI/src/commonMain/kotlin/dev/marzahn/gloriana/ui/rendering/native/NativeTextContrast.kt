package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.graphics.Color
import dev.marzahn.gloriana.ui.components.contrastRatio

private const val MIN_CONTRAST_RATIO = 3f

internal fun resolveTextColor(requested: Color?, surface: Color, fallback: Color): Color =
  if (requested != null && contrastRatio(requested, surface) >= MIN_CONTRAST_RATIO) requested else fallback

internal fun resolveBlockTextColor(requested: Color?, blockBackground: Color): Color {
  val blackContrast = contrastRatio(Color.Black, blockBackground)
  val whiteContrast = contrastRatio(Color.White, blockBackground)
  val fallback = if (whiteContrast >= blackContrast) Color.White else Color.Black
  return resolveTextColor(requested, blockBackground, fallback)
}

internal fun textColorOn(
  inline: InlineCss,
  background: Color,
  surface: Color,
  baseColor: Color,
): Color = when {
  inline.background != null -> resolveBlockTextColor(inline.color, inline.background)
  background != Color.Unspecified -> resolveTextColor(
    inline.color ?: baseColor,
    background,
    resolveBlockTextColor(inline.color, background),
  )
  inline.color != null -> resolveTextColor(inline.color, surface, baseColor)
  else -> baseColor
}
