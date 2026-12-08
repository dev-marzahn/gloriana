package dev.marzahn.gloriana.ui.navigation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import kotlin.math.abs

internal fun isRed(color: Color): Boolean = color.red > 0.8f && color.green < 0.2f && color.blue < 0.2f

internal fun isBlue(color: Color): Boolean = color.blue > 0.8f && color.red < 0.2f && color.green < 0.2f

internal fun isGreen(color: Color): Boolean = color.green > 0.7f && color.red < 0.35f && color.blue < 0.35f

internal fun hasGreenTint(color: Color): Boolean = color.green - maxOf(color.red, color.blue) > 0.05f

internal fun isCloseTo(actual: Color, expected: Color): Boolean =
  abs(actual.red - expected.red) < 0.02f &&
    abs(actual.green - expected.green) < 0.02f &&
    abs(actual.blue - expected.blue) < 0.02f

internal fun ImageBitmap.hasColor(predicate: (Color) -> Boolean): Boolean =
  hasColorIn(Rect(0f, 0f, width.toFloat(), height.toFloat()), predicate)

internal fun ImageBitmap.hasColorIn(bounds: Rect, predicate: (Color) -> Boolean): Boolean {
  val pixels = toPixelMap()
  val startX = bounds.left.toInt().coerceIn(0, width - 1)
  val endX = bounds.right.toInt().coerceIn(startX, width - 1)
  val startY = bounds.top.toInt().coerceIn(0, height - 1)
  val endY = bounds.bottom.toInt().coerceIn(startY, height - 1)
  for (y in startY..endY step 2) {
    for (x in startX..endX step 2) {
      if (predicate(pixels[x, y])) return true
    }
  }
  return false
}
