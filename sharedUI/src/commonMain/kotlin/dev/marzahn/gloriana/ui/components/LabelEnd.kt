package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp

@Stable
internal class LabelEnd {
  var content: (@Composable () -> Unit)? by mutableStateOf(null)
  var hostedLabel: String? by mutableStateOf(null)
  var labelClaimed: Boolean by mutableStateOf(false)

  @Composable
  fun Shown(modifier: Modifier = Modifier) {
    content?.let { content -> Box(modifier.centeredWithoutGrowingRow()) { content() } }
  }
}

private val LocalLabelEnd = staticCompositionLocalOf<LabelEnd?> { null }

@Composable
internal fun HostingLabelEnd(end: LabelEnd, content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalLabelEnd provides end, content = content)
}

@Composable
internal fun WithoutHostedFieldLabel(content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalLabelEnd provides null, content = content)
}

@Composable
internal fun claimHostedFieldLabel(explicitLabel: String?): String? {
  val end = if (explicitLabel == null) LocalLabelEnd.current else null
  val hosted = end?.hostedLabel
  if (end != null && hosted != null) {
    if (!end.labelClaimed) end.labelClaimed = true
    DisposableEffect(end) {
      end.labelClaimed = true
      onDispose { end.labelClaimed = false }
    }
  }
  return explicitLabel ?: hosted
}

@Composable
internal fun AtLabelEnd(content: @Composable () -> Unit) {
  val end = checkNotNull(LocalLabelEnd.current) { "AtLabelEnd needs a LabelledField or HostingLabelEnd around it" }
  val latest by rememberUpdatedState(content)
  DisposableEffect(end) {
    end.content = { latest() }
    onDispose { end.content = null }
  }
}

@Composable
internal fun LabelledFieldLayout(
  gap: Dp,
  field: @Composable () -> Unit,
  header: @Composable () -> Unit,
  note: @Composable () -> Unit,
  modifier: Modifier = Modifier,
) {
  Layout(
    contents = listOf(field, header, note),
    modifier = modifier,
  ) { (fieldMeasurables, headerMeasurables, noteMeasurables), constraints ->
    val gapPx = gap.roundToPx()
    val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
    val ordered = listOf(headerMeasurables, fieldMeasurables, noteMeasurables)
      .flatMap { group -> group.map { it.measure(childConstraints) } }
    val width = ordered.maxOfOrNull { it.width }?.coerceIn(constraints.minWidth, constraints.maxWidth)
      ?: constraints.minWidth
    val totalHeight = ordered.sumOf { it.height } + (ordered.size - 1).coerceAtLeast(0) * gapPx
    val height = totalHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(width, height) {
      var y = 0
      ordered.forEach { placeable ->
        placeable.placeRelative(0, y)
        y += placeable.height + gapPx
      }
    }
  }
}
