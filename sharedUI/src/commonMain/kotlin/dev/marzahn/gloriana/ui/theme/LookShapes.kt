package dev.marzahn.gloriana.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import dev.marzahn.elizabeth.ElizabethTokens

@Immutable
class LookShapes(base: Dp, val pressed: PressedRadii) {
  val panelRadius: Dp = base
  val controlRadius: Dp = base * CONTROL_SHARE
  val tagRadius: Dp = base * TAG_SHARE

  val panel = RoundedCornerShape(panelRadius)
  val control = RoundedCornerShape(controlRadius)
  val tag = RoundedCornerShape(tagRadius)
  val pill = CircleShape
  val sheet = RoundedCornerShape(topStart = panelRadius, topEnd = panelRadius)

  val material = Shapes(extraSmall = tag, small = control, medium = control, large = panel, extraLarge = panel)

  private companion object {
    val CONTROL_SHARE = ElizabethTokens.radiusBrand / ElizabethTokens.radiusBrandLg
    val TAG_SHARE = ElizabethTokens.radiusTag / ElizabethTokens.radiusBrandLg
  }
}
