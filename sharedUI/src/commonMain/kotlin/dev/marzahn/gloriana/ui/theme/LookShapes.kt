package dev.marzahn.gloriana.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import dev.marzahn.elizabeth.ElizabethTokens

@Immutable
class LookShapes(base: Dp) {
  val panelRadius: Dp = base
  val controlRadius: Dp = base * CONTROL_SHARE
  val tagRadius: Dp = base * TAG_SHARE
  val radiusSmall: Dp = base * SMALL_SHARE
  val radiusMedium: Dp = base * MEDIUM_SHARE

  val panel = RoundedCornerShape(panelRadius)
  val control = RoundedCornerShape(controlRadius)
  val tag = RoundedCornerShape(tagRadius)
  val small = RoundedCornerShape(radiusSmall)
  val medium = RoundedCornerShape(radiusMedium)
  val panelRow: Shape = InsetShape(radiusMedium, ElizabethTokens.space4 + ElizabethTokens.hairline)
  val pill = CircleShape
  val sheet = RoundedCornerShape(topStart = panelRadius, topEnd = panelRadius)

  val material = Shapes(extraSmall = tag, small = control, medium = control, large = panel, extraLarge = panel)

  private companion object {
    val CONTROL_SHARE = ElizabethTokens.radiusBrand / ElizabethTokens.radiusBrandLg
    val TAG_SHARE = ElizabethTokens.radiusTag / ElizabethTokens.radiusBrandLg
    val SMALL_SHARE = ElizabethTokens.radiusSmall / ElizabethTokens.radiusBrandLg
    val MEDIUM_SHARE = ElizabethTokens.radiusMedium / ElizabethTokens.radiusBrandLg
  }
}

private class InsetShape(private val radius: Dp, private val inset: Dp) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
    Outline.Rounded(RoundRect(size.toRect().deflate(inset.toPx()), CornerRadius(radius.toPx())))
  }
}
