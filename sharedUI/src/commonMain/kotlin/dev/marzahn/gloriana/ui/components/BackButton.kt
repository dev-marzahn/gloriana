package dev.marzahn.gloriana.ui.components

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back
import dev.marzahn.gloriana.ui.resources.back_to
import dev.marzahn.gloriana.ui.resources.ic_arrow_back_tight_20
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabledControlColors
import dev.marzahn.gloriana.ui.theme.pressedCorners
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val BackButtonFillMinSize = ButtonSize.S.minHeight
private val ArrowWidth = 12.dp
private val BackButtonTargetVerticalPadding = 4.dp

@Composable
fun BackButton(
  label: String?,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  spokenLabel: String? = null,
) {
  val destination = label?.takeIf { it.isNotBlank() }
  val spoken = spokenLabel ?: spokenBackTo(destination)
  val button: @Composable () -> Unit = { BackButtonFace(destination, spoken, onBack, enabled, modifier) }
  if (destination == null) {
    GlorianaTooltip(spoken) { button() }
  } else {
    button()
  }
}

@Composable
private fun spokenBackTo(destination: String?): String =
  if (destination == null) stringResource(Res.string.back) else stringResource(Res.string.back_to, destination)

@Composable
private fun BackButtonFace(
  label: String?,
  spokenLabel: String,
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
  val besideArrowAlone = (BackButtonFillMinSize - ArrowWidth) / 2
  val beforeArrow = if (label == null) besideArrowAlone else spacing.s8
  val afterContent = if (label == null) besideArrowAlone else spacing.s12
  Box(
    modifier
      .pullStartBy(gutter)
      .semantics { contentDescription = spokenLabel }
      .pressTarget(interactionSource, enabled, takesFocus = true, onBack)
      .padding(
        start = gutter - beforeArrow,
        top = BackButtonTargetVerticalPadding,
        bottom = BackButtonTargetVerticalPadding,
      ),
  ) {
    Row(
      Modifier
        .heightIn(min = BackButtonFillMinSize)
        .indication(interactionSource, fill)
        .padding(start = beforeArrow, end = afterContent, top = spacing.s10, bottom = spacing.s10),
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(painterResource(Res.drawable.ic_arrow_back_tight_20), contentDescription = null, tint = contentColor)
      if (label != null) {
        Text(
          label,
          Modifier.unheard(AnnotatedString(label)),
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
