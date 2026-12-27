package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateLookColor

internal class RowLook(val fill: Color, val edge: Color, val mark: Color, val name: Color)

@Composable
internal fun rowLook(selected: Boolean, liveChanges: Int): RowLook {
  val colors = GlorianaTheme.colors
  val fill by animateLookColor(colors.accentSoft.shownWhen(selected))
  val highlightFill by animateLookColor(if (selected) colors.surface3 else colors.accentSoft)
  val edge by animateLookColor(colors.accentRing.shownWhen(selected))
  val mark by animateLookColor(colors.accent.shownWhen(selected))
  val name by animateLookColor(if (selected) colors.accentText else colors.text)
  val highlight by rememberLiveChangeHighlight(liveChanges)
  return RowLook(lerp(fill, highlightFill, highlight), edge, mark, name)
}

private fun Color.shownWhen(shown: Boolean): Color = if (shown) this else copy(alpha = 0f)

@Composable
private fun rememberLiveChangeHighlight(liveChanges: Int): State<Float> {
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  val highlight = remember { Animatable(0f) }
  val changesBeforeShown = remember { liveChanges }
  LaunchedEffect(liveChanges) {
    if (liveChanges == changesBeforeShown || reducedMotion) {
      highlight.snapTo(0f)
    } else {
      highlight.animateTo(1f, motion.fade { fast })
      highlight.animateTo(0f, motion.fade { default })
    }
  }
  return highlight.asState()
}

internal fun Modifier.startMark(color: Color, shape: CornerBasedShape): Modifier {
  val square = CornerSize(0.dp)
  val endRounded = shape.copy(topStart = square, bottomStart = square)
  return drawBehind {
    val inset = ElizabethTokens.space8.toPx()
    val mark = Size(ElizabethTokens.space4.toPx(), size.height - inset * 2)
    val left = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - mark.width
    translate(left, inset) { drawOutline(endRounded.createOutline(mark, layoutDirection, this), color) }
  }
}
