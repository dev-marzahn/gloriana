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
import dev.marzahn.gloriana.ui.resources.ic_arrow_back_tight
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.interactionState
import dev.marzahn.gloriana.ui.theme.pick
import dev.marzahn.gloriana.ui.theme.pressedCorners
import org.jetbrains.compose.resources.painterResource

private val BackButtonFillMinHeight = 40.dp
private val BackButtonTargetVerticalPadding = 4.dp

@Composable
fun BackButton(label: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  val gutter = GlorianaTheme.gutter
  val colors = GlorianaTheme.colors
  val interactionSource = remember { MutableInteractionSource() }
  val shapes = GlorianaTheme.shapes
  val corners = interactionSource.pressedCorners(shapes.control, shapes.pressed.control)
  val fill = remember(corners) { GlorianaIndication(corners.drawShape) }
  val contentColor by animateLookColor(
    interactionSource.interactionState().pick(colors.textMuted, colors.text),
  )
  val fillStartInset = gutter - spacing.s8
  Box(
    modifier
      .pullStartBy(gutter)
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        role = Role.Button,
        onClick = onBack,
      )
      .padding(start = fillStartInset, top = BackButtonTargetVerticalPadding, bottom = BackButtonTargetVerticalPadding),
  ) {
    Row(
      Modifier
        .heightIn(min = BackButtonFillMinHeight)
        .indication(interactionSource, fill)
        .padding(start = spacing.s8, end = spacing.s12, top = spacing.s10, bottom = spacing.s10),
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(painterResource(Res.drawable.ic_arrow_back_tight), contentDescription = null, tint = contentColor)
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
