package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp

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
