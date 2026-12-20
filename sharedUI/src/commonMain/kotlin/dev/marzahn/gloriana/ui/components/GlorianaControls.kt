package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.edit_item
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.theme.GlorianaIndication.Feedback
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

internal val IconButtonSize = ButtonSize.S.minHeight
private val TonalIconSize = 18.dp

@Composable
internal fun iconButtonInset(desired: Dp): Dp = GlorianaTheme.widthClass.gapPast(IconButtonSize, desired)

private fun buttonSizeFor(size: Dp): ButtonSize = when {
  size <= ButtonSize.XS.minHeight -> ButtonSize.XS
  size <= ButtonSize.S.minHeight -> ButtonSize.S
  else -> ButtonSize.M
}

@Composable
private fun iconButtonWidth(size: Dp, width: IconButtonWidth): Dp {
  val scale = buttonSizeFor(size).scale()
  return when (width) {
    IconButtonWidth.Uniform -> size
    IconButtonWidth.Narrow -> size - scale.narrowInset
    IconButtonWidth.Wide -> size + scale.wideOutset
  }
}

@Composable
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
private fun iconToggleLook(kind: IconButtonKind, checked: Boolean): ControlLook {
  val colors = GlorianaTheme.colors
  return when (kind) {
    IconButtonKind.Ghost -> ControlLook(
      Color.Transparent,
      if (checked) colors.accentText else colors.text,
      hasContainer = false,
    )
    IconButtonKind.Filled -> ControlLook(
      if (checked) colors.accent else colors.surface2,
      if (checked) colors.accentFg else colors.text,
      hasContainer = true,
    )
    IconButtonKind.Tonal -> ControlLook(
      if (checked) colors.accentContainer else colors.surface2,
      if (checked) colors.onAccentContainer else colors.text,
      hasContainer = true,
    )
    IconButtonKind.Outlined -> ControlLook(
      if (checked) colors.inverse else Color.Transparent,
      if (checked) colors.inverseFg else colors.text,
      hasContainer = checked,
      border = if (checked) Color.Transparent else colors.borderStrong,
      onInverse = checked,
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
  width: IconButtonWidth = IconButtonWidth.Uniform,
  tooltip: String = contentDescription,
  edge: EdgeAlignment? = null,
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
  width,
  tooltip,
  edge,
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
  width: IconButtonWidth = IconButtonWidth.Uniform,
  tooltip: String = contentDescription,
  edge: EdgeAlignment? = null,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val look = iconButtonLook(kind)
  val visuals = rememberControlVisuals(look, enabled, buttonSizeFor(size), square = false, interactionSource)
  val boxWidth = iconButtonWidth(size, width)
  val aligned = if (edge != null) modifier.inkOnInset(icon, edge.inset, edge.edge) else modifier
  val iconModifier = if (kind == IconButtonKind.Tonal) Modifier.size(TonalIconSize) else Modifier
  val interaction = Modifier.buttonInteraction(
    interactionSource,
    enabled = enabled,
    takesFocus = takesFocus,
    stateDescription = stateDescription,
    onClick = onClick,
  )
  val outer = if (targetPadding != null) interaction.padding(targetPadding) else Modifier
  val face = Modifier.size(width = boxWidth, height = size).then(if (targetPadding != null) Modifier else interaction)
  GlorianaTooltip(tooltip, aligned) {
    ControlFrame(
      interactionSource,
      visuals.corners.drawShape,
      outer,
      Feedback.Standard,
      visuals.content,
      look.onInverse,
    ) {
      Surface(
        modifier = face,
        shape = visuals.corners.clipShape,
        color = visuals.container,
        contentColor = visuals.content,
        border = visuals.border,
      ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription, iconModifier) }
      }
    }
  }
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
) = GlorianaIconToggle(
  painterResource(if (checked) checkedIcon else icon),
  contentDescription,
  checked,
  onCheckedChange,
  modifier,
  kind = kind,
  size = size,
  width = width,
  enabled = enabled,
  tooltip = tooltip,
  edge = edge,
)

@Composable
fun GlorianaIconToggle(
  icon: Painter,
  contentDescription: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  kind: IconButtonKind = IconButtonKind.Ghost,
  size: Dp = IconButtonSize,
  width: IconButtonWidth = IconButtonWidth.Uniform,
  enabled: Boolean = true,
  tooltip: String = contentDescription,
  edge: EdgeAlignment? = null,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val look = iconToggleLook(kind, checked)
  val square = checked && kind != IconButtonKind.Ghost
  val visuals = rememberControlVisuals(look, enabled, buttonSizeFor(size), square, interactionSource)
  val boxWidth = iconButtonWidth(size, width)
  val aligned = if (edge != null) modifier.inkOnInset(icon, edge.inset, edge.edge) else modifier
  GlorianaTooltip(tooltip, aligned) {
    ControlFrame(
      interactionSource,
      visuals.corners.drawShape,
      Modifier,
      Feedback.Standard,
      visuals.content,
      look.onInverse,
    ) {
      Surface(
        Modifier
          .size(width = boxWidth, height = size)
          .toggleable(
            checked,
            interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange,
          ),
        shape = visuals.corners.clipShape,
        color = visuals.container,
        contentColor = visuals.content,
        border = visuals.border,
      ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription) }
      }
    }
  }
}
