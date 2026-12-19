package dev.marzahn.gloriana.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

@Immutable
internal data class TightenedShape(val rest: CornerSize, val pressed: Dp, val tightness: Float) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val restRadius = rest.toPx(size, density)
    val pressedRadius = with(density) { pressed.toPx() }
    val radius = (restRadius + (pressedRadius - restRadius) * tightness).coerceIn(0f, size.minDimension / 2)
    return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(radius)))
  }
}

@Stable
internal class PressedCorners(
  private val rest: CornerSize,
  private val pressed: Dp,
  private val tightness: State<Float>,
) {
  val clipShape: Shape get() = TightenedShape(rest, pressed, tightness.value)

  val drawShape: Shape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
      clipShape.createOutline(size, layoutDirection, density)
  }
}

@Composable
internal fun InteractionSource.pressedCorners(rest: CornerBasedShape, pressed: Dp): PressedCorners {
  val isPressed by collectIsPressedAsState()
  val spec = if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.spatial.fast.spec<Float>()
  val tightness = animateFloatAsState(if (isPressed) 1f else 0f, spec, label = "pressed corners")
  return remember(rest, pressed, tightness) { PressedCorners(rest.topStart, pressed, tightness) }
}
