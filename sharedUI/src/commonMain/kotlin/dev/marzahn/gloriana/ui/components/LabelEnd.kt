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

enum class LabelPlace { InsideField, Above }

@Stable
internal class LabelEnd {
  var content: (@Composable () -> Unit)? by mutableStateOf(null)
  var hostedLabel: String? by mutableStateOf(null)
  var labelClaimed: Boolean by mutableStateOf(false)
  var fieldEnabled: Boolean by mutableStateOf(true)

  @Composable
  fun Shown(modifier: Modifier = Modifier) {
    val besideLabel = if (labelClaimed) modifier else modifier.centeredWithoutGrowingRow()
    content?.let { content -> Box(besideLabel) { content() } }
  }
}

private val LocalLabelEnd = staticCompositionLocalOf<LabelEnd?> { null }

@Composable
internal fun HostingLabelEnd(end: LabelEnd, content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalLabelEnd provides end, content = content)
}

@Composable
internal fun claimHostedFieldLabel(): String? {
  val end = LocalLabelEnd.current
  val hosted = end?.hostedLabel ?: return null
  if (!end.labelClaimed) end.labelClaimed = true
  DisposableEffect(end) {
    end.labelClaimed = true
    onDispose { end.labelClaimed = false }
  }
  return hosted
}

@Composable
internal fun TellLabelWhetherEnabled(enabled: Boolean) {
  val end = LocalLabelEnd.current ?: return
  DisposableEffect(end, enabled) {
    end.fieldEnabled = enabled
    onDispose { end.fieldEnabled = true }
  }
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
  field: @Composable () -> Unit,
  header: @Composable () -> Unit,
  note: @Composable () -> Unit,
  modifier: Modifier = Modifier,
) {
  Layout(
    contents = listOf(field, header, note),
    modifier = modifier,
  ) { (fieldMeasurables, headerMeasurables, noteMeasurables), constraints ->
    val gapPx = FieldHintGap.roundToPx()
    val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
    val ordered = listOf(headerMeasurables, fieldMeasurables, noteMeasurables)
      .flatMap { group -> group.map { it.measure(childConstraints) } }
    val width = ordered.maxOfOrNull { it.width }?.coerceIn(constraints.minWidth, constraints.maxWidth)
      ?: constraints.minWidth
    var bottom = 0
    val tops = ordered.mapIndexed { index, child ->
      val gapAbove = if (index == 0) 0 else minOf(gapPx, child.height)
      val top = bottom + gapAbove
      bottom = top + child.height
      top
    }
    layout(width, bottom.coerceIn(constraints.minHeight, constraints.maxHeight)) {
      ordered.forEachIndexed { index, child -> child.placeRelative(0, tops[index]) }
    }
  }
}
