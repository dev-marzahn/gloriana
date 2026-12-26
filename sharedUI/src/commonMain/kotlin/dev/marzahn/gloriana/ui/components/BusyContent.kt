package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.ui.theme.animateControlAlpha
import kotlin.math.roundToInt

@Composable
internal fun BusyContent(
  busy: Boolean,
  spacing: Dp,
  trailing: (@Composable () -> Unit)?,
  content: @Composable () -> Unit,
) {
  val progress = animateControlAlpha(if (busy) 1f else 0f, label = "busy")
  Layout(
    content = {
      Box { content() }
      Box(Modifier.graphicsLayer { alpha = 1f - progress.value }) { trailing?.invoke() }
      Box(Modifier.graphicsLayer { alpha = progress.value }) { RunningDot(color = LocalContentColor.current) }
    },
  ) { (labelMeasurable, trailingMeasurable, dotMeasurable), constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val trailingPlaceable = trailingMeasurable.measure(loose)
    val dotPlaceable = dotMeasurable.measure(loose)
    val slotWidth = maxOf(trailingPlaceable.width, dotPlaceable.width)
    val gap = spacing.roundToPx()
    val labelMaxWidth = if (constraints.hasBoundedWidth) {
      (constraints.maxWidth - gap - slotWidth).coerceAtLeast(0)
    } else {
      Constraints.Infinity
    }
    val labelPlaceable = labelMeasurable.measure(loose.copy(maxWidth = labelMaxWidth))
    val rowWidth = labelPlaceable.width + gap + slotWidth
    val width = rowWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
    val height = maxOf(labelPlaceable.height, trailingPlaceable.height, dotPlaceable.height)
      .coerceIn(constraints.minHeight, constraints.maxHeight)
    val besideSlot = (width - rowWidth) / 2
    val alone = (width - labelPlaceable.width) / 2
    val slotCentre = besideSlot + labelPlaceable.width + gap + slotWidth / 2
    layout(width, height) {
      val atRest = if (trailing == null) alone else besideSlot
      val labelX = (atRest + (besideSlot - atRest) * progress.value).roundToInt()
      labelPlaceable.placeRelative(labelX, (height - labelPlaceable.height) / 2)
      listOf(trailingPlaceable, dotPlaceable).forEach { slot ->
        slot.placeRelative(slotCentre - slot.width / 2, (height - slot.height) / 2)
      }
    }
  }
}
