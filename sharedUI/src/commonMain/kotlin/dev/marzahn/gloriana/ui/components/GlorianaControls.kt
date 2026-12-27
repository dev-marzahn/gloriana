package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.edit_item
import dev.marzahn.gloriana.ui.resources.ic_edit_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

internal val IconButtonSize = ButtonSize.S.minHeight

@Composable
@ReadOnlyComposable
internal fun iconButtonInset(desired: Dp): Dp = GlorianaTheme.widthClass.gapPast(IconButtonSize, desired)

private fun buttonSizeFor(size: Dp): ButtonSize = when {
  size <= ButtonSize.XS.minHeight -> ButtonSize.XS
  size <= ButtonSize.S.minHeight -> ButtonSize.S
  else -> ButtonSize.M
}

private fun Painter.sizeAtHeight(height: Dp): DpSize =
  DpSize(height * (intrinsicSize.width / intrinsicSize.height), height)

@Composable
@ReadOnlyComposable
private fun iconButtonLook(kind: IconButtonKind): ControlLook {
  val colors = GlorianaTheme.colors
  return when (kind) {
    IconButtonKind.Ghost -> ControlLook(Color.Transparent, colors.text, hasContainer = false)
    IconButtonKind.Filled -> ControlLook(colors.accent, colors.accentFg, hasContainer = true)
    IconButtonKind.Tonal -> ControlLook(colors.accentContainer, colors.onAccentContainer, hasContainer = true)
    IconButtonKind.Outlined -> ControlLook(
      Color.Transparent,
      colors.text,
      hasContainer = false,
      border = colors.borderStrong,
    )
  }
}

@Composable
@ReadOnlyComposable
private fun iconToggleLook(kind: IconButtonKind, checked: Boolean): ControlLook {
  val colors = GlorianaTheme.colors
  return when (kind) {
    IconButtonKind.Ghost ->
      ControlLook(Color.Transparent, if (checked) colors.accentText else colors.text, hasContainer = false)
    IconButtonKind.Filled, IconButtonKind.Tonal ->
      if (checked) iconButtonLook(kind) else ControlLook(colors.surface2, colors.text, hasContainer = true)
    IconButtonKind.Outlined ->
      if (checked) {
        ControlLook(colors.inverse, colors.inverseFg, hasContainer = true)
      } else {
        iconButtonLook(kind)
      }
  }
}

private class IconFace(
  val icon: DrawableResource,
  val contentDescription: String,
  val iconSize: Dp,
  val height: Dp,
  val width: IconButtonWidth,
  val look: ControlLook,
  val corners: TighteningCorners,
)

@Composable
private fun IconControl(
  face: IconFace,
  enabled: Boolean,
  tooltip: String,
  edge: EdgeAlignment?,
  interactionSource: MutableInteractionSource,
  area: PressArea,
  modifier: Modifier = Modifier,
) {
  val painter = painterResource(face.icon)
  val drawnIcon = painter.sizeAtHeight(face.iconSize)
  val width = buttonSizeFor(face.height).scale().iconButton.widthOf(face.height, face.width)
  GlorianaTooltip(tooltip, modifier.inkOnEdge(drawnIcon.width, edge)) {
    ControlSurface(
      interactionSource,
      rememberControlVisuals(face.look, enabled, face.corners, interactionSource),
      area.aroundFace,
      Modifier.size(width, face.height).then(area.onFace),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(painter, face.contentDescription, Modifier.markingIconEdge().size(drawnIcon))
      }
    }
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
  iconSize: Dp = buttonSizeFor(size).scale().iconButton.icon,
  kind: IconButtonKind = IconButtonKind.Ghost,
  takesFocus: Boolean = true,
  targetPadding: PaddingValues? = null,
  width: IconButtonWidth = IconButtonWidth.Uniform,
  tooltip: String = contentDescription,
  edge: EdgeAlignment? = null,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val corners = buttonSizeFor(size).scale().round
  val face = IconFace(icon, contentDescription, iconSize, height = size, width, iconButtonLook(kind), corners)
  val press = Modifier
    .describingState(stateDescription)
    .pressTarget(interactionSource, enabled, takesFocus, onClick)
  IconControl(face, enabled, tooltip, edge, interactionSource, PressArea(press, targetPadding), modifier)
}

@Composable
fun EditPencil(
  name: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  size: Dp = ButtonSize.XS.minHeight,
  enabled: Boolean = true,
  kind: IconButtonKind = IconButtonKind.Tonal,
) = GlorianaIconButton(
  Res.drawable.ic_edit_20,
  stringResource(Res.string.edit_item, name),
  onClick,
  modifier = modifier,
  enabled = enabled,
  size = size,
  iconSize = ButtonIconSize,
  kind = kind,
)

@Composable
fun GlorianaIconToggle(
  icon: DrawableResource,
  contentDescription: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  checkedIcon: DrawableResource = icon,
  kind: IconButtonKind = IconButtonKind.Ghost,
  size: Dp = IconButtonSize,
  width: IconButtonWidth = IconButtonWidth.Uniform,
  enabled: Boolean = true,
  tooltip: String = contentDescription,
  edge: EdgeAlignment? = null,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val scale = buttonSizeFor(size).scale()
  val corners = if (checked && kind != IconButtonKind.Ghost) scale.square else scale.round
  val shownIcon = if (checked) checkedIcon else icon
  val look = iconToggleLook(kind, checked)
  val face = IconFace(shownIcon, contentDescription, scale.iconButton.icon, height = size, width, look, corners)
  val toggle = Modifier.toggleable(
    checked,
    interactionSource,
    indication = null,
    enabled = enabled,
    role = Role.Switch,
    onValueChange = onCheckedChange,
  )
  IconControl(face, enabled, tooltip, edge, interactionSource, PressArea(toggle, targetPadding = null), modifier)
}
