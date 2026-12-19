package dev.marzahn.gloriana.ui.rendering.web.document

import kotlin.math.abs
import kotlin.math.roundToInt

private const val ALPHA_SHIFT = 24
private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8
private const val CHANNEL_MASK = 0xFF
private const val MAX_CHANNEL = 255f
private const val PERCENT_SCALE = 100f
private const val TENTHS_SCALE = 10f
private const val THOUSANDTHS_SCALE = 1000f
private const val THOUSANDTHS_DIGITS = 3

internal object CssColor {
  fun of(argb: Int): String {
    val alpha = (argb ushr ALPHA_SHIFT) and CHANNEL_MASK
    val red = (argb ushr RED_SHIFT) and CHANNEL_MASK
    val green = (argb ushr GREEN_SHIFT) and CHANNEL_MASK
    val blue = argb and CHANNEL_MASK
    if (alpha == CHANNEL_MASK) {
      return "rgb($red,$green,$blue)"
    }
    val alphaPercent = ((alpha / MAX_CHANNEL) * PERCENT_SCALE).roundToInt()
    val alphaText = when (alphaPercent) {
      0 -> "0"
      PERCENT_SCALE.toInt() -> "1"
      else -> "0.${alphaPercent.toString().padStart(2, '0')}"
    }
    return "rgba($red,$green,$blue,$alphaText)"
  }
}

internal object CssNumber {
  fun tenths(value: Float): String {
    val tenths = (value * TENTHS_SCALE).roundToInt()
    val whole = tenths / TENTHS_SCALE.toInt()
    val fraction = tenths % TENTHS_SCALE.toInt()
    return if (fraction == 0) whole.toString() else "$whole.$fraction"
  }

  fun thousandths(value: Float): String {
    val scaled = (value * THOUSANDTHS_SCALE).roundToInt()
    val sign = if (scaled < 0) "-" else ""
    val magnitude = abs(scaled)
    val whole = magnitude / THOUSANDTHS_SCALE.toInt()
    val fraction = (magnitude % THOUSANDTHS_SCALE.toInt()).toString().padStart(THOUSANDTHS_DIGITS, '0').trimEnd('0')
    return if (fraction.isEmpty()) "$sign$whole" else "$sign$whole.$fraction"
  }
}
