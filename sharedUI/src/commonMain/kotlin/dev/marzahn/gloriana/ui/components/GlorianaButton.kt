package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.InteractionState
import dev.marzahn.gloriana.ui.theme.disabled
import dev.marzahn.gloriana.ui.theme.disabledUnless
import dev.marzahn.gloriana.ui.theme.fillFor
import dev.marzahn.gloriana.ui.theme.interactionState
import dev.marzahn.gloriana.ui.theme.pick
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

enum class ButtonKind { Primary, Secondary, Ghost, Danger }

enum class ButtonSize(val minHeight: Dp) { Regular(40.dp), Medium(36.dp), Small(32.dp), ExtraSmall(24.dp) }

private val ExtraSmallMinWidth = 48.dp

private class ButtonMetrics(
  val start: Dp,
  val end: Dp,
  val vertical: Dp,
  val label: TextStyle,
  val minWidth: Dp,
) {
  val padding = PaddingValues(start = start, top = vertical, end = end, bottom = vertical)
}

@Composable
private fun buttonMetrics(size: ButtonSize, chipEnded: Boolean): ButtonMetrics {
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  return when {
    size == ButtonSize.ExtraSmall ->
      ButtonMetrics(spacing.s8, spacing.s8, spacing.s4, type.labelMedium, ExtraSmallMinWidth)
    chipEnded -> ButtonMetrics(spacing.s20, spacing.s6, 0.dp, type.labelLarge, ButtonDefaults.MinWidth)
    else -> ButtonMetrics(spacing.s14, spacing.s14, 0.dp, type.labelLarge, ButtonDefaults.MinWidth)
  }
}

enum class LabelEdge { Padded, FlushStart }

private val ChipSize = 28.dp
private val IconSize = 18.dp

private fun Modifier.pulledInBy(start: Dp, edge: LabelEdge): Modifier = when (edge) {
  LabelEdge.Padded -> this
  LabelEdge.FlushStart -> layout { measurable, constraints ->
    val pull = start.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = pull))
    layout((placeable.width - pull).coerceAtLeast(0), placeable.height) { placeable.placeRelative(-pull, 0) }
  }
}

private class ButtonLook(
  val surface: ControlSurfaceSpec,
  val content: Color,
)

@Composable
private fun buttonLook(kind: ButtonKind, state: InteractionState): ButtonLook {
  val colors = GlorianaTheme.colors
  val shapes = GlorianaTheme.shapes
  return when (kind) {
    ButtonKind.Primary -> ButtonLook(
      surface = ControlSurfaceSpec(
        corners = shapes.pill,
        pressedRadius = shapes.pressed.pill,
        container = state.pick(colors.accent, colors.accentHover),
      ),
      content = colors.accentFg,
    )
    ButtonKind.Secondary -> ButtonLook(
      surface = ControlSurfaceSpec(
        corners = shapes.control,
        pressedRadius = shapes.pressed.control,
        container = state.pick(colors.raised, colors.fillFor(state)),
        shadow = GlorianaTheme.shadows.soft,
        border = colors.borderStrong,
      ),
      content = colors.text,
    )
    ButtonKind.Ghost -> ButtonLook(
      surface = ControlSurfaceSpec(
        corners = shapes.control,
        pressedRadius = shapes.pressed.control,
        container = colors.fillFor(state),
      ),
      content = colors.textMuted,
    )
    ButtonKind.Danger -> ButtonLook(
      surface = ControlSurfaceSpec(
        corners = shapes.control,
        pressedRadius = shapes.pressed.control,
        container = state.pick(colors.danger, colors.dangerText),
      ),
      content = colors.onDanger,
    )
  }
}

@Composable
fun GlorianaButton(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  kind: ButtonKind = ButtonKind.Secondary,
  icon: DrawableResource? = null,
  size: ButtonSize = ButtonSize.Regular,
  enabled: Boolean = true,
  stateDescription: String? = null,
  running: Boolean = false,
  spokenLabel: String? = null,
  labelLines: Int = Int.MAX_VALUE,
  labelEdge: LabelEdge = LabelEdge.Padded,
  targetPadding: PaddingValues? = null,
  takesFocus: Boolean = true,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val look = buttonLook(kind, interactionSource.interactionState())
  val surface = rememberControlSurface(interactionSource, look.surface, enabled)
  val metrics = buttonMetrics(size, chipEnded = kind == ButtonKind.Primary && icon != null)
  val padding = metrics.padding
  val frame = modifier.pulledInBy(metrics.start, labelEdge)
  val face = surface.shadowModifier
    .describingState(stateDescription)
    .speaking(spokenLabel)
    .heightIn(min = size.minHeight)
    .widthIn(min = metrics.minWidth)
  val content: @Composable RowScope.() -> Unit = {
    ButtonContent(label, metrics.label, spokenLabel, labelLines, running, icon, kind, enabled)
  }
  if (targetPadding != null) {
    val target = frame.paddedTarget(interactionSource, targetPadding, enabled, takesFocus, onClick)
    ControlFrame(interactionSource, surface.corners.drawShape, target) {
      ButtonFace(look, surface, enabled, padding, face, content)
    }
  } else {
    ControlFrame(interactionSource, surface.corners.drawShape, frame) {
      Button(
        onClick = onClick,
        modifier = face.unfocusableUnless(takesFocus),
        enabled = enabled,
        shape = surface.corners.clipShape,
        colors = ButtonDefaults.buttonColors(
          containerColor = surface.container,
          contentColor = look.content,
          disabledContainerColor = look.surface.container.disabled(),
          disabledContentColor = look.content.disabled(),
        ),
        elevation = null,
        border = surface.border,
        contentPadding = padding,
        interactionSource = interactionSource,
        content = content,
      )
    }
  }
}

@Composable
private fun ButtonFace(
  look: ButtonLook,
  surface: ResolvedControlSurface,
  enabled: Boolean,
  padding: PaddingValues,
  modifier: Modifier = Modifier,
  content: @Composable RowScope.() -> Unit,
) {
  Surface(
    modifier = modifier,
    shape = surface.corners.clipShape,
    color = if (enabled) surface.container else look.surface.container.disabled(),
    contentColor = look.content.disabledUnless(enabled),
    border = surface.border,
  ) {
    Row(
      Modifier.padding(padding),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
      content = content,
    )
  }
}

@Composable
private fun RowScope.ButtonContent(
  label: String,
  style: TextStyle,
  spokenLabel: String?,
  labelLines: Int,
  running: Boolean,
  icon: DrawableResource?,
  kind: ButtonKind,
  enabled: Boolean,
) {
  val shownOnly = if (spokenLabel == null) Modifier else Modifier.unheard(AnnotatedString(label))
  Text(
    label,
    shownOnly,
    style = style,
    maxLines = labelLines,
    overflow = TextOverflow.Ellipsis,
  )
  if (running || icon != null) Spacer(Modifier.width(GlorianaTheme.spacing.s8))
  if (running) {
    RunningDot()
  } else if (icon != null) {
    ButtonIcon(icon, chip = kind == ButtonKind.Primary, enabled = enabled)
  }
}

private fun Modifier.speaking(label: String?): Modifier =
  if (label == null) this else semantics { contentDescription = label }

@Composable
private fun ButtonIcon(icon: DrawableResource, chip: Boolean, enabled: Boolean) {
  val chipModifier = if (chip) {
    val chipColor = GlorianaTheme.colors.accentChip.disabledUnless(enabled)
    Modifier.size(ChipSize).background(chipColor, GlorianaTheme.shapes.pill)
  } else {
    Modifier
  }
  Box(chipModifier, contentAlignment = Alignment.Center) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSize))
  }
}
