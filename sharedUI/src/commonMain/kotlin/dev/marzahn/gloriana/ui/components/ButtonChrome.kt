package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaIndication.Feedback
import dev.marzahn.gloriana.ui.theme.PressedCorners
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabledControlColors
import dev.marzahn.gloriana.ui.theme.pressedCorners

internal class ControlLook(
  val container: Color,
  val content: Color,
  val hasContainer: Boolean,
  val border: Color = Color.Transparent,
  val onInverse: Boolean = false,
)

internal class ControlVisuals(
  val container: Color,
  val content: Color,
  val border: BorderStroke?,
  val corners: PressedCorners,
  val onInverse: Boolean,
)

@Composable
internal fun rememberControlVisuals(
  look: ControlLook,
  enabled: Boolean,
  corners: TighteningCorners,
  interactionSource: InteractionSource,
): ControlVisuals {
  val disabled = disabledControlColors(hasContainer = look.hasContainer, hasBorder = look.border.alpha > 0f)
  val container by animateLookColor(if (enabled) look.container else disabled.container)
  val content by animateLookColor(if (enabled) look.content else disabled.content)
  val borderColor by animateLookColor(if (enabled) look.border else disabled.border)
  val border = if (borderColor.alpha > 0f) BorderStroke(ElizabethTokens.hairline, borderColor) else null
  val pressedCorners = interactionSource.pressedCorners(corners.rest, corners.pressed)
  return ControlVisuals(container, content, border, pressedCorners, look.onInverse)
}

internal class PressArea(press: Modifier, targetPadding: PaddingValues?) {
  val aroundFace: Modifier = if (targetPadding == null) Modifier else press.padding(targetPadding)
  val onFace: Modifier = if (targetPadding == null) press else Modifier
}

@Composable
internal fun ControlSurface(
  interactionSource: MutableInteractionSource,
  visuals: ControlVisuals,
  modifier: Modifier = Modifier,
  faceModifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val corners = visuals.corners
  ControlFrame(
    interactionSource,
    corners.drawShape,
    modifier,
    Feedback.Standard,
    visuals.content,
    visuals.onInverse,
  ) {
    Surface(
      faceModifier,
      shape = corners.clipShape,
      color = visuals.container,
      contentColor = visuals.content,
      border = visuals.border,
      content = content,
    )
  }
}
