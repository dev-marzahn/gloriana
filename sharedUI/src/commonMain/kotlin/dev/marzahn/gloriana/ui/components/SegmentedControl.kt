package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabledUnless
import dev.marzahn.gloriana.ui.theme.lookShadow
import kotlin.math.roundToInt

private val TrackInset = 3.dp
private val SegmentMinHeight = 30.dp

class Segment<T>(val value: T, val label: String, val enabled: Boolean = true)

enum class SegmentWidth { Scrolling, Filling, FillingWhereItFits }

@Composable
fun <T> SegmentedControl(
  segments: List<Segment<T>>,
  selected: T,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  width: SegmentWidth = SegmentWidth.Scrolling,
  enabled: Boolean = true,
) {
  val colors = GlorianaTheme.colors
  val shapes = GlorianaTheme.shapes
  val track = Modifier.background(colors.surface2, shapes.control).padding(TrackInset).selectableGroup()
  var chosenSpan by remember { mutableStateOf<IntRange?>(null) }
  val segmentViews = @Composable { each: Modifier ->
    segments.forEach { segment ->
      val chosen = segment.value == selected
      val placed = if (chosen) Modifier.onPlaced { chosenSpan = it.horizontalSpan() } else Modifier
      SegmentView(segment, chosen, enabled && segment.enabled, { onSelect(segment.value) }, placed.then(each))
    }
  }
  when (width) {
    SegmentWidth.Filling ->
      Row(modifier.fillMaxWidth().then(track), verticalAlignment = Alignment.CenterVertically) {
        segmentViews(Modifier.weight(1f))
      }
    SegmentWidth.Scrolling -> Box(modifier.then(rememberTrackScroll(chosenSpan))) {
      Row(track, verticalAlignment = Alignment.CenterVertically) { segmentViews(Modifier) }
    }
    SegmentWidth.FillingWhereItFits ->
      SpreadRow(modifier.then(rememberTrackScroll(chosenSpan)).then(track)) { segmentViews(Modifier) }
  }
}

@Composable
private fun rememberTrackScroll(chosenSpan: IntRange?): Modifier {
  val scroll = rememberScrollState()
  var viewport by remember { mutableIntStateOf(0) }
  LaunchedEffect(chosenSpan, viewport) { chosenSpan?.let { scroll.show(it, viewport) } }
  return Modifier.fillMaxWidth().onSizeChanged { viewport = it.width }.horizontalScroll(scroll)
}

@Composable
private fun SpreadRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Layout(content, modifier) { measurables, constraints ->
    val widths = spreadWidths(measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }, constraints.minWidth)
    val placeables = measurables.zip(widths) { measurable, width ->
      measurable.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = constraints.maxHeight))
    }
    val height = placeables.maxOfOrNull { it.height } ?: 0
    layout(maxOf(widths.sum(), constraints.minWidth), height) {
      var x = 0
      placeables.forEach { placeable ->
        placeable.place(x, (height - placeable.height) / 2)
        x += placeable.width
      }
    }
  }
}

internal fun spreadWidths(naturals: List<Int>, least: Int): List<Int> {
  val extra = least - naturals.sum()
  if (naturals.isEmpty() || extra <= 0) return naturals
  val equal = least / naturals.size
  val widths = if (naturals.all { it <= equal }) {
    naturals.map { equal }
  } else {
    naturals.map { it + extra / naturals.size }
  }
  return widths.dropLast(1) + (widths.last() + least - widths.sum())
}

private fun LayoutCoordinates.horizontalSpan(): IntRange {
  val start = positionInParent().x.roundToInt()
  return start..start + size.width
}

private suspend fun ScrollState.show(span: IntRange, viewport: Int) {
  val target = when {
    viewport == 0 -> return
    span.first < value -> span.first
    span.last > value + viewport -> span.last - viewport
    else -> return
  }
  animateScrollTo(target)
}

@Composable
private fun SegmentView(
  segment: Segment<*>,
  chosen: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val shape = RoundedCornerShape(GlorianaTheme.shapes.controlRadius - TrackInset)
  val fill by animateLookColor(if (chosen) colors.raised else Color.Transparent)
  Box(
    modifier
      .selectable(
        chosen,
        enabled = enabled,
        role = Role.Tab,
        interactionSource = null,
        indication = GlorianaIndication(shape),
        onClick = onClick,
      )
      .minimumInteractiveComponentSize()
      .heightIn(min = SegmentMinHeight)
      .then(if (chosen) Modifier.lookShadow(GlorianaTheme.shadows.soft, shape) else Modifier)
      .background(fill, shape)
      .padding(horizontal = GlorianaTheme.spacing.s12),
    contentAlignment = Alignment.Center,
  ) {
    val textColor = if (chosen) colors.text else colors.textMuted
    Text(
      segment.label,
      style = GlorianaTheme.type.material.labelLarge,
      color = textColor.disabledUnless(enabled),
      maxLines = 1,
    )
  }
}
