package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.takeOrElse
import dev.marzahn.gloriana.ui.characters.fields.CssColor
import dev.marzahn.gloriana.ui.components.contrastRatio
import dev.marzahn.gloriana.ui.components.readsOn

internal data class TextPaint(
  private val app: Color,
  val surface: Color,
  val drawn: Color = app,
  val written: Color = Color.Unspecified,
  val fill: Color = Color.Transparent,
) {
  val current: Color get() = written.takeOrElse { drawn }

  fun inside(css: InlineCss, appFill: Color = Color.Transparent): TextPaint {
    val around = if (css.color == TextColor.App) app else drawn
    val color = when (val own = css.color) {
      null, TextColor.Written(CssColor.Current) -> written
      TextColor.App -> Color.Unspecified
      is TextColor.Written -> own.color.resolve(current)
    }
    val ownFill = css.background?.resolve(color.takeOrElse { around }) ?: appFill
    val behind = ownFill.compositeOver(surface)
    return copy(surface = behind, drawn = readable(behind, color, around), written = color, fill = ownFill)
  }

  fun appColor(color: Color): Color = readable(surface, color, drawn)
}

internal fun resolveTextColor(requested: Color, surface: Color, fallback: Color): Color =
  if (requested.readsOn(surface)) requested else fallback

private fun readable(surface: Color, requested: Color, around: Color): Color =
  listOf(requested, around).firstOrNull { it.readsOn(surface) }
    ?: listOf(Color.White, Color.Black).maxBy { contrastRatio(it, surface) }
