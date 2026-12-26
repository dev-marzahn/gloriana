package dev.marzahn.gloriana.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color

enum class InteractionState { Rest, Hovered, Pressed }

fun <T> InteractionState.pick(rest: T, active: T): T = if (this == InteractionState.Rest) rest else active

@Composable
internal fun InteractionSource.interactionState(): InteractionState {
  val hovered by collectIsHoveredAsState()
  val pressed by collectIsPressedAsState()
  return when {
    pressed -> InteractionState.Pressed
    hovered -> InteractionState.Hovered
    else -> InteractionState.Rest
  }
}

@Composable
internal fun animateLookColor(target: Color, label: String = "fill"): State<Color> =
  animateColorAsState(
    targetValue = target,
    animationSpec = if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.effects.fast.spec(),
    label = label,
  )
