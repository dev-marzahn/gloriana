package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

private const val CONTRAST_OFFSET = 0.05f

internal fun contrastRatio(foreground: Color, background: Color): Float {
  val lighter = maxOf(foreground.luminance(), background.luminance())
  val darker = minOf(foreground.luminance(), background.luminance())
  return (lighter + CONTRAST_OFFSET) / (darker + CONTRAST_OFFSET)
}
