package dev.marzahn.gloriana.ui.rendering.web.snapshots

import kotlin.math.roundToInt

private const val ALPHA_SHIFT = 24
private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8
private const val CHANNEL_MASK = 0xFF
private const val MAX_CHANNEL = 255f
private const val PERCENT_SCALE = 100f
private const val TENTHS_SCALE = 10f

object SnapshotDocument {
  fun baseStylesheet(environment: SnapshotEnvironment, textColorArgb: Int): String {
    val scheme = if (environment.theme.dark) "dark" else "light"
    val textColor = argbToCssRgba(textColorArgb)
    val linkColor = argbToCssRgba(environment.theme.linkColorArgb)
    val fontSize = formatTenths(environment.fontSizeCssPx)
    return buildString {
      append(":root{color-scheme:").append(scheme).append(";}")
      append("html,body{margin:0;padding:0;background:transparent;")
      append("color:").append(textColor).append(";")
      append("font-size:").append(fontSize).append("px;")
      append("line-height:1.5;font-family:sans-serif;overflow-wrap:anywhere;box-sizing:border-box;}")
      append("*,*::before,*::after{box-sizing:inherit;}")
      append("a{color:").append(linkColor).append(";}")
      append("img{max-width:100%;height:auto;}")
    }
  }

  private fun argbToCssRgba(argb: Int): String {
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

  private fun formatTenths(value: Float): String {
    val tenths = (value * TENTHS_SCALE).roundToInt()
    val whole = tenths / TENTHS_SCALE.toInt()
    val fraction = tenths % TENTHS_SCALE.toInt()
    return if (fraction == 0) whole.toString() else "$whole.$fraction"
  }
}
