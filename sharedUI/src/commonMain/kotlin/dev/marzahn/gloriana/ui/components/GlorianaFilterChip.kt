package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabledControlColors
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val ChipHeightRegular = ElizabethTokens.targetDense
private val ChipHeightDense = ElizabethTokens.iconSmall + ElizabethTokens.space8
private val ChipIconSize = ElizabethTokens.iconInline
private val ClearCircleSize = ElizabethTokens.iconSmall
private val ClearCircleInset = (ClearCircleSize - ChipIconSize) / 2
private val WidthClass.chipHeight: Dp get() = if (pointerDense) ChipHeightDense else ChipHeightRegular

class FilterChipClear(val description: String, val onClick: () -> Unit)

private data class ChipPalette(
  val container: Color,
  val border: Color,
  val content: Color,
)

@Composable
private fun chipPalette(selected: Boolean, enabled: Boolean): ChipPalette {
  val colors = GlorianaTheme.colors
  val disabled = disabledControlColors(hasContainer = selected, hasBorder = !selected)
  return ChipPalette(
    container = when {
      !enabled -> disabled.container
      selected -> colors.accentSoft
      else -> Color.Transparent
    },
    border = when {
      !enabled -> disabled.border
      selected -> Color.Transparent
      else -> colors.borderStrong
    },
    content = when {
      !enabled -> disabled.content
      selected -> colors.accentText
      else -> colors.textMuted
    },
  )
}

@Composable
private fun fadeFastSpec(): FiniteAnimationSpec<Float> =
  if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.fade { fast }

@Composable
private fun chipInteractionModifier(
  picker: Boolean,
  selected: Boolean,
  enabled: Boolean,
  expanded: Boolean,
  source: MutableInteractionSource,
  onClick: () -> Unit,
): Modifier {
  if (!picker) {
    return Modifier
      .toggleable(
        value = selected,
        interactionSource = source,
        indication = null,
        enabled = enabled,
        role = Role.Checkbox,
        onValueChange = { onClick() },
      )
      .semantics { this.selected = selected }
  }
  val expandedLabel = stringResource(if (expanded) Res.string.details_expanded else Res.string.details_collapsed)
  return Modifier
    .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
    .semantics {
      this.selected = selected
      stateDescription = expandedLabel
    }
}

@Composable
fun GlorianaFilterChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  leadingIcon: DrawableResource,
  modifier: Modifier = Modifier,
  selectedLeadingIcon: DrawableResource = leadingIcon,
  trailingIcon: DrawableResource? = null,
  clear: FilterChipClear? = null,
  enabled: Boolean = true,
  picker: Boolean = false,
  expanded: Boolean = false,
  interactionSource: MutableInteractionSource? = null,
) {
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  val height = GlorianaTheme.widthClass.chipHeight
  val horizontalPadding = if (GlorianaTheme.widthClass.pointerDense) spacing.s8 else spacing.s12
  val source = interactionSource ?: remember { MutableInteractionSource() }
  val palette = chipPalette(selected, enabled)
  val containerColor by animateLookColor(palette.container, label = "chip-container")
  val borderColor by animateLookColor(palette.border, label = "chip-border")
  val contentColor by animateLookColor(palette.content, label = "chip-content")
  val interaction = chipInteractionModifier(
    picker = picker,
    selected = selected,
    enabled = enabled,
    expanded = expanded,
    source = source,
    onClick = onClick,
  )

  CompositionLocalProvider(LocalContentColor provides contentColor) {
    Row(
      modifier
        .then(interaction)
        .indication(source, GlorianaIndication(shape))
        .heightIn(min = height)
        .background(containerColor, shape)
        .border(ElizabethTokens.hairline, borderColor, shape)
        .padding(horizontal = ElizabethTokens.hairline + horizontalPadding),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
      val activeIcon = if (selected) selectedLeadingIcon else leadingIcon
      Crossfade(targetState = activeIcon, animationSpec = fadeFastSpec(), label = "chip-leading-icon") { icon ->
        Icon(painterResource(icon), null, Modifier.size(ChipIconSize), tint = contentColor)
      }
      Text(label, style = GlorianaTheme.type.material.labelLarge, color = contentColor, maxLines = 1)
      ChipTrailing(clear, trailingIcon, enabled, expanded, contentColor)
    }
  }
}

@Composable
private fun ChipTrailing(
  clear: FilterChipClear?,
  trailingIcon: DrawableResource?,
  enabled: Boolean,
  expanded: Boolean,
  contentColor: Color,
) {
  val arrowRotation = animateFloatAsState(
    targetValue = if (expanded) 180f else 0f,
    animationSpec = spatialFastSpec(),
    label = "chip-arrow",
  )
  when {
    clear != null -> ChipClearButton(clear, enabled, contentColor)
    trailingIcon != null -> {
      Icon(
        painterResource(trailingIcon),
        null,
        Modifier.size(ChipIconSize).graphicsLayer { rotationZ = arrowRotation.value },
        tint = contentColor,
      )
    }
  }
}

@Composable
private fun ChipClearButton(clear: FilterChipClear, enabled: Boolean, contentColor: Color) {
  val source = remember { MutableInteractionSource() }
  Box(Modifier.size(ChipIconSize), contentAlignment = Alignment.Center) {
    Box(
      Modifier
        .requiredSize(GlorianaTheme.widthClass.run { targetBox(min = chipHeight) })
        .semantics { contentDescription = clear.description }
        .clickable(
          interactionSource = source,
          indication = null,
          enabled = enabled,
          role = Role.Button,
          onClick = clear.onClick,
        ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        painterResource(Res.drawable.ic_close),
        null,
        Modifier
          .indication(source, GlorianaIndication(GlorianaTheme.shapes.pill))
          .padding(ClearCircleInset)
          .size(ChipIconSize),
        tint = contentColor,
      )
    }
  }
}
