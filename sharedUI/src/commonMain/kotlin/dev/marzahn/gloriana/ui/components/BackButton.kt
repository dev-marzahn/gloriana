package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back
import dev.marzahn.gloriana.ui.resources.ic_arrow_back_tight
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabledControlColors
import dev.marzahn.gloriana.ui.theme.pressedCorners
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val BackButtonFillMinHeight = ButtonSize.S.minHeight
private val BackButtonTargetVerticalPadding = 4.dp

@Composable
fun BackButton(
  label: String?,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val destination = label?.takeIf { it.isNotBlank() }
  val backText = if (destination == null) stringResource(Res.string.back) else null
  val button: @Composable () -> Unit = {
    BackButtonFace(destination, backText, onBack, enabled, modifier)
  }
  if (backText != null) {
    GlorianaTooltip(backText) { button() }
  } else {
    button()
  }
}

@Composable
private fun BackButtonFace(
  label: String?,
  backText: String?,
  onBack: () -> Unit,
  enabled: Boolean,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val gutter = GlorianaTheme.gutter
  val colors = GlorianaTheme.colors
  val interactionSource = remember { MutableInteractionSource() }
  val shapes = GlorianaTheme.shapes
  val corners = interactionSource.pressedCorners(shapes.pill, shapes.radiusMedium)
  val fill = remember(corners) { GlorianaIndication(corners.drawShape) }
  val disabled = disabledControlColors(hasContainer = false)
  val contentColor by animateLookColor(if (enabled) colors.text else disabled.content)
  val fillStartInset = gutter - spacing.s8
  Box(
    modifier
      .pullStartBy(gutter)
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        role = Role.Button,
        onClick = onBack,
      )
      .padding(
        start = fillStartInset,
        top = BackButtonTargetVerticalPadding,
        bottom = BackButtonTargetVerticalPadding,
      ),
  ) {
    Row(
      Modifier
        .heightIn(min = BackButtonFillMinHeight)
        .indication(interactionSource, fill)
        .padding(start = spacing.s8, end = spacing.s12, top = spacing.s10, bottom = spacing.s10),
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(painterResource(Res.drawable.ic_arrow_back_tight), contentDescription = backText, tint = contentColor)
      if (label != null) {
        Text(
          label,
          style = GlorianaTheme.type.material.labelLarge,
          color = contentColor,
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

private fun Modifier.pullStartBy(pull: Dp): Modifier = layout { measurable, constraints ->
  val pullPx = pull.roundToPx()
  val widened = constraints.copy(
    minWidth = 0,
    maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + pullPx else Constraints.Infinity,
  )
  val placeable = measurable.measure(widened)
  layout((placeable.width - pullPx).coerceAtLeast(0), placeable.height) {
    placeable.placeRelative(-pullPx, 0)
  }
}
