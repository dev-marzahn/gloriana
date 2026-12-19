package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.edit_item
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.InteractionState
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.LookShadow
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabled
import dev.marzahn.gloriana.ui.theme.disabledUnless
import dev.marzahn.gloriana.ui.theme.fillFor
import dev.marzahn.gloriana.ui.theme.interactionState
import dev.marzahn.gloriana.ui.theme.lookShadow
import dev.marzahn.gloriana.ui.theme.pick
import dev.marzahn.gloriana.ui.theme.pressedCorners
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

internal val IconButtonSize = 40.dp
private val TonalIconSize = 18.dp
private const val TONAL_HOVER_OVERLAY_ALPHA = 0.08f
private const val TONAL_PRESS_OVERLAY_ALPHA = 0.14f

@Composable
internal fun iconButtonInset(desired: Dp): Dp = GlorianaTheme.widthClass.gapPast(IconButtonSize, desired)

private class IconButtonLook(
  val corners: CornerBasedShape,
  val pressedRadius: Dp,
  val container: Color,
  val disabledContainer: Color,
  val border: Color?,
  val shadow: LookShadow?,
  val iconModifier: Modifier = Modifier,
)

private fun LookColors.tonalContainer(state: InteractionState): Color = when (state) {
  InteractionState.Rest -> surface3
  InteractionState.Hovered -> text.copy(alpha = TONAL_HOVER_OVERLAY_ALPHA).compositeOver(surface3)
  InteractionState.Pressed -> text.copy(alpha = TONAL_PRESS_OVERLAY_ALPHA).compositeOver(surface3)
}

@Composable
private fun iconButtonLook(kind: IconButtonKind, state: InteractionState, size: Dp): IconButtonLook {
  val colors = GlorianaTheme.colors
  val shapes = GlorianaTheme.shapes
  val pressedCircleRadius = if (size < IconButtonSize) shapes.pressed.smallCircle else shapes.pressed.circle
  return when (kind) {
    IconButtonKind.Ghost -> IconButtonLook(
      corners = shapes.control,
      pressedRadius = shapes.pressed.control,
      container = colors.fillFor(state),
      disabledContainer = Color.Transparent,
      border = null,
      shadow = null,
    )
    IconButtonKind.Outlined -> IconButtonLook(
      corners = shapes.pill,
      pressedRadius = pressedCircleRadius,
      container = state.pick(colors.raised, colors.fillFor(state)),
      disabledContainer = colors.raised.disabled(),
      border = colors.borderStrong,
      shadow = GlorianaTheme.shadows.soft,
    )
    IconButtonKind.Tonal -> IconButtonLook(
      corners = shapes.pill,
      pressedRadius = pressedCircleRadius,
      container = colors.tonalContainer(state),
      disabledContainer = colors.surface3.disabled(),
      border = null,
      shadow = null,
      iconModifier = Modifier.size(TonalIconSize),
    )
  }
}

@Composable
fun GlorianaIconButton(
  icon: DrawableResource,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  stateDescription: String? = null,
  size: Dp = IconButtonSize,
  kind: IconButtonKind = IconButtonKind.Ghost,
  takesFocus: Boolean = true,
  targetPadding: PaddingValues? = null,
) = GlorianaIconButton(
  painterResource(icon),
  contentDescription,
  onClick,
  modifier,
  enabled,
  stateDescription,
  size,
  kind,
  takesFocus,
  targetPadding,
)

@Composable
fun GlorianaIconButton(
  icon: Painter,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  stateDescription: String? = null,
  size: Dp = IconButtonSize,
  kind: IconButtonKind = IconButtonKind.Ghost,
  takesFocus: Boolean = true,
  targetPadding: PaddingValues? = null,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val colors = GlorianaTheme.colors
  val look = iconButtonLook(kind, interactionSource.interactionState(), size)
  val corners = interactionSource.pressedCorners(look.corners, look.pressedRadius)
  val container by animateLookColor(look.container)
  val shadow = if (enabled) look.shadow else null
  val border = look.border?.let { BorderStroke(1.dp, it.disabledUnless(enabled)) }
  val faceColor = if (enabled) container else look.disabledContainer
  val iconColor = colors.textMuted.disabledUnless(enabled)
  val face = Modifier
    .then(if (shadow != null) Modifier.lookShadow(shadow, corners.clipShape) else Modifier)
    .size(size)
    .describingState(stateDescription)
  val glyph: @Composable () -> Unit = { Icon(icon, contentDescription, look.iconModifier) }
  if (targetPadding != null) {
    val target = modifier.paddedTarget(interactionSource, targetPadding, enabled, takesFocus, onClick)
    ControlFrame(interactionSource, corners.drawShape, target) {
      Surface(face, shape = corners.clipShape, color = faceColor, contentColor = iconColor, border = border) {
        Box(contentAlignment = Alignment.Center) { glyph() }
      }
    }
  } else {
    ControlFrame(interactionSource, corners.drawShape, modifier) {
      OutlinedIconButton(
        onClick = onClick,
        modifier = face.unfocusableUnless(takesFocus),
        enabled = enabled,
        shape = corners.clipShape,
        colors = IconButtonDefaults.outlinedIconButtonColors(
          containerColor = faceColor,
          contentColor = iconColor,
          disabledContainerColor = faceColor,
          disabledContentColor = iconColor,
        ),
        border = border,
        interactionSource = interactionSource,
        content = glyph,
      )
    }
  }
}

@Composable
fun EditPencil(
  name: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  size: Dp = IconButtonSize,
  enabled: Boolean = true,
  kind: IconButtonKind = IconButtonKind.Ghost,
) = GlorianaIconButton(
  Res.drawable.ic_edit,
  stringResource(Res.string.edit_item, name),
  onClick,
  modifier = modifier,
  enabled = enabled,
  size = size,
  kind = kind,
)

@Composable
fun GlorianaIconToggle(
  icon: Painter,
  contentDescription: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  tint: Color = GlorianaTheme.colors.textMuted,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  val checkedFill by animateLookColor(if (checked) colors.accentSoft else colors.accentSoft.copy(alpha = 0f))
  val interactionFill by animateLookColor(colors.fillFor(interactionSource.interactionState()))
  ControlFrame(interactionSource, shape, modifier) {
    Box(
      Modifier
        .size(IconButtonSize)
        .background(checkedFill, shape)
        .background(interactionFill, shape)
        .toggleable(
          checked,
          interactionSource,
          indication = null,
          role = Role.Switch,
          onValueChange = onCheckedChange,
        ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(icon, contentDescription, tint = tint)
    }
  }
}

private fun LookColors.uncheckedTrack(state: InteractionState): Color = when (state) {
  InteractionState.Rest -> surface2
  InteractionState.Hovered -> surface3
  InteractionState.Pressed -> border
}

private fun LookColors.checkedTrack(state: InteractionState): Color = state.pick(accent, accentHover)

@Composable
fun GlorianaSwitch(
  checked: Boolean,
  onCheckedChange: ((Boolean) -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  label: String? = null,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val state = interactionSource.interactionState()
  val colors = GlorianaTheme.colors
  val checkedTrack by animateLookColor(colors.checkedTrack(state))
  val uncheckedTrack by animateLookColor(colors.uncheckedTrack(state))
  ControlFrame(interactionSource, GlorianaTheme.shapes.pill, modifier) {
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = if (label == null) Modifier else Modifier.semantics { contentDescription = label },
      enabled = enabled,
      colors = SwitchDefaults.colors(
        checkedThumbColor = colors.accentFg,
        checkedTrackColor = checkedTrack,
        checkedBorderColor = Color.Transparent,
        checkedIconColor = colors.accent,
        uncheckedThumbColor = colors.textSubtle,
        uncheckedTrackColor = uncheckedTrack,
        uncheckedBorderColor = colors.textSubtle,
        uncheckedIconColor = colors.surface2,
        disabledCheckedThumbColor = colors.accentFg.disabled(),
        disabledCheckedTrackColor = colors.accent.disabled(),
        disabledCheckedBorderColor = Color.Transparent,
        disabledCheckedIconColor = colors.accent.disabled(),
        disabledUncheckedThumbColor = colors.textSubtle.disabled(),
        disabledUncheckedTrackColor = colors.surface2.disabled(),
        disabledUncheckedBorderColor = colors.textSubtle.disabled(),
        disabledUncheckedIconColor = colors.surface2.disabled(),
      ),
      interactionSource = interactionSource,
    )
  }
}
