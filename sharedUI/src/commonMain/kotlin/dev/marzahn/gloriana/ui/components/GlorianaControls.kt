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

private class DrawnIcon(val painter: Painter, val contentDescription: String, height: Dp) {
  val size = DpSize(height * (painter.intrinsicSize.width / painter.intrinsicSize.height), height)
}

private class IconFace(
  private val height: Dp,
  private val width: IconButtonWidth,
  val look: ControlLook,
  val corners: TighteningCorners,
) {
  @Composable
  fun size(): DpSize = DpSize(buttonSizeFor(height).scale().iconButton.widthOf(height, width), height)
}

@Composable
private fun IconControl(
  icon: DrawnIcon,
  face: IconFace,
  enabled: Boolean,
  tooltip: String,
  edge: EdgeAlignment?,
  interactionSource: MutableInteractionSource,
  area: PressArea,
  modifier: Modifier = Modifier,
) {
  val faceSize = face.size()
  GlorianaTooltip(tooltip, modifier.inkOnEdge(icon.size.width, edge)) {
    ControlSurface(
      interactionSource,
      rememberControlVisuals(face.look, enabled, face.corners, interactionSource),
      area.aroundFace,
      Modifier.size(faceSize).then(area.onFace),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(icon.painter, icon.contentDescription, Modifier.markingIconEdge().size(icon.size))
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
  val drawnIcon = DrawnIcon(painterResource(icon), contentDescription, iconSize)
  val face = IconFace(height = size, width, iconButtonLook(kind), corners = buttonSizeFor(size).scale().round)
  val press = Modifier
    .describingState(stateDescription)
    .pressTarget(interactionSource, enabled, takesFocus, onClick)
  IconControl(drawnIcon, face, enabled, tooltip, edge, interactionSource, PressArea(press, targetPadding), modifier)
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
  val shownIcon = painterResource(if (checked) checkedIcon else icon)
  val drawnIcon = DrawnIcon(shownIcon, contentDescription, scale.iconButton.icon)
  val face = IconFace(height = size, width, iconToggleLook(kind, checked), corners)
  val toggle = Modifier.toggleable(
    checked,
    interactionSource,
    indication = null,
    enabled = enabled,
    role = Role.Switch,
    onValueChange = onCheckedChange,
  )
  val area = PressArea(toggle, targetPadding = null)
  IconControl(drawnIcon, face, enabled, tooltip, edge, interactionSource, area, modifier)
}
