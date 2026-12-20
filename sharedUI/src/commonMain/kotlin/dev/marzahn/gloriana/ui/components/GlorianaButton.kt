package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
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
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaIndication.Feedback
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookShapes
import dev.marzahn.gloriana.ui.theme.PressedCorners
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabledControlColors
import dev.marzahn.gloriana.ui.theme.pressedCorners
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

enum class ButtonKind { Primary, Tonal, Secondary, Ghost, Inverse, Danger, DangerTonal }

enum class ButtonSize(val minHeight: Dp) {
  XS(ElizabethTokens.targetDense),
  S(ElizabethTokens.targetDense + ElizabethTokens.space8),
  M(ElizabethTokens.targetDense + ElizabethTokens.space24),
  Shortcut(ElizabethTokens.space24),
}

enum class LabelEdge { Padded, FlushStart }

private val ShortcutMinWidth = ElizabethTokens.targetTouch
private val IconSize = 18.dp

internal class ButtonScale(
  val startPadding: Dp,
  val endPadding: Dp,
  val verticalPadding: Dp,
  val iconGap: Dp,
  val chipSize: Dp,
  val minWidth: Dp,
  val narrowInset: Dp,
  val wideOutset: Dp,
  val roundPressedRadius: Dp,
  val squareRestShape: CornerBasedShape,
  val squarePressedRadius: Dp,
  val labelStyle: TextStyle,
) {
  fun padding(minHeight: Dp, chipEnded: Boolean): PaddingValues {
    val end = if (chipEnded && chipSize > 0.dp) (minHeight - chipSize) / 2 else endPadding
    return PaddingValues(start = startPadding, top = verticalPadding, end = end, bottom = verticalPadding)
  }

  fun cornerSpec(shapes: LookShapes, square: Boolean): Pair<CornerBasedShape, Dp> =
    if (square) squareRestShape to squarePressedRadius else shapes.pill to roundPressedRadius
}

@Composable
internal fun ButtonSize.scale(): ButtonScale {
  val spacing = GlorianaTheme.spacing
  val shapes = GlorianaTheme.shapes
  val type = GlorianaTheme.type.material
  return when (this) {
    ButtonSize.Shortcut -> ButtonScale(
      spacing.s8, spacing.s8, spacing.s4, spacing.s4, 0.dp, ShortcutMinWidth,
      spacing.s4, spacing.s8, shapes.radiusSmall, shapes.medium, shapes.radiusSmall, type.labelMedium,
    )
    ButtonSize.XS -> ButtonScale(
      spacing.s12, spacing.s12, 0.dp, spacing.s4, spacing.s24, ButtonDefaults.MinWidth,
      spacing.s4, spacing.s8, shapes.radiusMedium, shapes.medium, shapes.radiusSmall, type.labelLarge,
    )
    ButtonSize.S -> ButtonScale(
      spacing.s16, spacing.s16, 0.dp, spacing.s8, ElizabethTokens.iconSmall + spacing.s8, ButtonDefaults.MinWidth,
      spacing.s8, spacing.s12, shapes.radiusMedium, shapes.medium, shapes.radiusSmall, type.labelLarge,
    )
    ButtonSize.M -> ButtonScale(
      spacing.s24, spacing.s24, 0.dp, spacing.s8, ElizabethTokens.iconDefault + spacing.s16, ButtonDefaults.MinWidth,
      spacing.s8, spacing.s16, shapes.panelRadius, shapes.panel, shapes.radiusMedium, type.labelLarge,
    )
  }
}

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
)

@Composable
internal fun rememberControlVisuals(
  look: ControlLook,
  enabled: Boolean,
  size: ButtonSize,
  square: Boolean,
  interactionSource: InteractionSource,
): ControlVisuals {
  val scale = size.scale()
  val (restShape, pressedRadius) = scale.cornerSpec(GlorianaTheme.shapes, square)
  val corners = interactionSource.pressedCorners(restShape, pressedRadius)
  val disabled = disabledControlColors(hasContainer = look.hasContainer, hasBorder = look.border.alpha > 0f)
  val container by animateLookColor(if (enabled) look.container else disabled.container)
  val content by animateLookColor(if (enabled) look.content else disabled.content)
  val borderColor by animateLookColor(if (enabled) look.border else disabled.border)
  val border = if (borderColor.alpha > 0f) BorderStroke(ElizabethTokens.hairline, borderColor) else null
  return ControlVisuals(container, content, border, corners)
}

internal fun Modifier.buttonInteraction(
  interactionSource: MutableInteractionSource,
  enabled: Boolean,
  takesFocus: Boolean,
  stateDescription: String?,
  busy: Boolean = false,
  onClick: () -> Unit,
): Modifier = unfocusableUnless(takesFocus)
  .describingState(stateDescription, live = busy)
  .clickable(
    interactionSource = interactionSource,
    indication = null,
    enabled = enabled,
    role = Role.Button,
    onClick = guardBusy(busy, onClick),
  )

private fun Modifier.pulledInBy(start: Dp, edge: LabelEdge): Modifier = when (edge) {
  LabelEdge.Padded -> this
  LabelEdge.FlushStart -> layout { measurable, constraints ->
    val pull = start.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = pull))
    layout((placeable.width - pull).coerceAtLeast(0), placeable.height) { placeable.placeRelative(-pull, 0) }
  }
}

@Composable
private fun buttonLook(kind: ButtonKind, opaqueSurface: Boolean): ControlLook {
  val colors = GlorianaTheme.colors
  return when (kind) {
    ButtonKind.Primary -> ControlLook(colors.accent, colors.accentFg, hasContainer = true)
    ButtonKind.Tonal -> ControlLook(colors.accentContainer, colors.onAccentContainer, hasContainer = true)
    ButtonKind.Secondary -> ControlLook(
      container = if (opaqueSurface) colors.raised else Color.Transparent,
      content = colors.text,
      hasContainer = opaqueSurface,
      border = colors.borderStrong,
    )
    ButtonKind.Ghost -> ControlLook(Color.Transparent, colors.text, hasContainer = false)
    ButtonKind.Inverse -> ControlLook(colors.inverse, colors.inverseFg, hasContainer = true, onInverse = true)
    ButtonKind.Danger -> ControlLook(colors.danger, colors.onDanger, hasContainer = true)
    ButtonKind.DangerTonal -> ControlLook(colors.dangerContainer, colors.onDangerContainer, hasContainer = true)
  }
}

@Composable
fun GlorianaButton(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  kind: ButtonKind = ButtonKind.Secondary,
  icon: DrawableResource? = null,
  size: ButtonSize = ButtonSize.S,
  enabled: Boolean = true,
  stateDescription: String? = null,
  running: Boolean = false,
  spokenLabel: String? = null,
  labelLines: Int = Int.MAX_VALUE,
  labelEdge: LabelEdge = LabelEdge.Padded,
  targetPadding: PaddingValues? = null,
  takesFocus: Boolean = true,
  opaqueSurface: Boolean = false,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val look = buttonLook(kind, opaqueSurface)
  val visuals = rememberControlVisuals(look, enabled, size, square = false, interactionSource)
  val scale = size.scale()
  val contentPadding = scale.padding(size.minHeight, chipEnded = kind == ButtonKind.Primary && icon != null)
  val frame = modifier.pulledInBy(scale.startPadding, labelEdge)
  val interaction = Modifier.buttonInteraction(
    interactionSource,
    enabled = enabled,
    takesFocus = takesFocus,
    stateDescription = stateDescription,
    busy = running,
    onClick = onClick,
  )
  val outer = if (targetPadding != null) frame.then(interaction).padding(targetPadding) else frame
  val face = Modifier
    .speaking(spokenLabel)
    .heightIn(min = size.minHeight)
    .widthIn(min = scale.minWidth)
    .then(if (targetPadding != null) Modifier else interaction)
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
      Row(
        Modifier.padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BusyContent(running) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            ButtonContent(label, scale, spokenLabel, labelLines, icon, kind, enabled)
          }
        }
      }
    }
  }
}

@Composable
private fun RowScope.ButtonContent(
  label: String,
  scale: ButtonScale,
  spokenLabel: String?,
  labelLines: Int,
  icon: DrawableResource?,
  kind: ButtonKind,
  enabled: Boolean,
) {
  val shownOnly = if (spokenLabel == null) Modifier else Modifier.unheard(AnnotatedString(label))
  Text(
    label,
    shownOnly,
    style = scale.labelStyle,
    maxLines = labelLines,
    overflow = TextOverflow.Ellipsis,
  )
  if (icon != null) {
    Spacer(Modifier.width(scale.iconGap))
    ButtonIcon(icon, chip = kind == ButtonKind.Primary, chipSize = scale.chipSize, enabled = enabled)
  }
}

private fun Modifier.speaking(label: String?): Modifier =
  if (label == null) this else semantics { contentDescription = label }

@Composable
private fun ButtonIcon(icon: DrawableResource, chip: Boolean, chipSize: Dp, enabled: Boolean) {
  val chipModifier = if (chip && chipSize > 0.dp) {
    val chipColor = if (enabled) GlorianaTheme.colors.accentChip else Color.Transparent
    Modifier.size(chipSize).background(chipColor, GlorianaTheme.shapes.pill)
  } else {
    Modifier
  }
  Box(chipModifier, contentAlignment = Alignment.Center) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSize))
  }
}
