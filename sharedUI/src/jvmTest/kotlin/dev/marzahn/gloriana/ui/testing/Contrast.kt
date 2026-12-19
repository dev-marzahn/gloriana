package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.assertTrue

const val TEXT_CONTRAST = 4.5f
const val GRAPHIC_CONTRAST = 3f

fun contrastBetween(first: Color, second: Color): Float {
  val lighter = max(first.luminance(), second.luminance())
  val darker = min(first.luminance(), second.luminance())
  return (lighter + 0.05f) / (darker + 0.05f)
}

fun assertContrast(name: String, foreground: Color, background: Color, minimum: Float) {
  assertAtLeast(name, contrastBetween(foreground, background), minimum)
}

fun assertAtLeast(name: String, ratio: Float, minimum: Float) {
  assertTrue(ratio >= minimum, "$name is $ratio:1, needs $minimum:1")
}

fun PixelMap.strongestContrastWithCorner(): Float {
  val ground = this[0, 0]
  return (0 until width).maxOf { x -> (0 until height).maxOf { y -> contrastBetween(this[x, y], ground) } }
}
