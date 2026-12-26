package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.LookShadow
import dev.marzahn.gloriana.ui.theme.PressedCorners
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabledUnless
import dev.marzahn.gloriana.ui.theme.lookShadow
import dev.marzahn.gloriana.ui.theme.pressedCorners

internal class ControlSurfaceSpec(
  val corners: CornerBasedShape,
  val pressedRadius: Dp,
  val container: Color,
  val shadow: LookShadow? = null,
  val border: Color? = null,
)

internal class ResolvedControlSurface(
  val corners: PressedCorners,
  val container: Color,
  val border: BorderStroke?,
  val shadowModifier: Modifier,
)

@Composable
internal fun rememberControlSurface(
  interactionSource: MutableInteractionSource,
  spec: ControlSurfaceSpec,
  enabled: Boolean,
): ResolvedControlSurface {
  val corners = interactionSource.pressedCorners(spec.corners, spec.pressedRadius)
  val container by animateLookColor(spec.container)
  val shadow = if (enabled) spec.shadow else null
  val border = spec.border?.let { BorderStroke(1.dp, it.disabledUnless(enabled)) }
  val shadowModifier = if (shadow != null) Modifier.lookShadow(shadow, corners.clipShape) else Modifier
  return ResolvedControlSurface(corners, container, border, shadowModifier)
}
