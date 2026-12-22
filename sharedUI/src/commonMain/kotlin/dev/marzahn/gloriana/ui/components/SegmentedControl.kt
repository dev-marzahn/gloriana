package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import dev.marzahn.gloriana.ui.theme.lookShadow

private val TrackInset = 3.dp
private val SegmentMinHeight = 30.dp
private val DrawnTop = HorizontalAlignmentLine(::minOf)
private val DrawnBottom = HorizontalAlignmentLine(::maxOf)

class Segment<T>(val value: T, val label: String, val enabled: Boolean = true, val count: SegmentCount? = null)

enum class SegmentWidth { Scrolling, Filling, FillingWhereItFits }

internal data class HorizontalSpan(val start: Int, val width: Int) {
  val end: Int get() = start + width
}

@Composable
fun <T> SegmentedControl(
  segments: List<Segment<T>>,
  selected: T,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  width: SegmentWidth = SegmentWidth.Scrolling,
  enabled: Boolean = true,
  scrollState: ScrollState? = null,
  edgePadding: Dp = 0.dp,
) {
  val chosenIndex = segments.indexOfFirst { it.value == selected }
  if (width == SegmentWidth.Filling) {
    SegmentedTrack(segments, chosenIndex, enabled, onSelect, width, modifier.fillMaxWidth())
    return
  }
  val scroll = scrollState ?: rememberScrollState()
  Box(
    modifier.fillMaxWidth().horizontalScroll(scroll),
    propagateMinConstraints = width == SegmentWidth.FillingWhereItFits,
  ) {
    val reveal = rememberChoiceReveal<T>(scroll)
    val track = with(reveal) { Modifier.revealing(segments, chosenIndex) }.padding(horizontal = edgePadding)
    SegmentedTrack(segments, chosenIndex, enabled, onSelect, width, track)
  }
}

@Composable
private fun <T> SegmentedTrack(
  segments: List<Segment<T>>,
  chosenIndex: Int,
  enabled: Boolean,
  onSelect: (T) -> Unit,
  width: SegmentWidth,
  modifier: Modifier = Modifier,
) {
  val pillShape = RoundedCornerShape(GlorianaTheme.shapes.controlRadius - TrackInset)
  val pillSlide = rememberPillSlide<T>()
  Layout(
    content = {
      Box(
        Modifier
          .lookShadow(GlorianaTheme.shadows.soft, pillShape)
          .background(GlorianaTheme.colors.raised, pillShape),
      )
      segments.forEachIndexed { index, segment ->
        SegmentView(
          segment = segment,
          chosen = index == chosenIndex,
          enabled = enabled && segment.enabled,
          shape = pillShape,
          onClick = { onSelect(segment.value) },
        )
      }
    },
    modifier = with(pillSlide) {
      modifier
        .selectableGroup()
        .background(GlorianaTheme.colors.surface2, GlorianaTheme.shapes.control)
        .padding(TrackInset)
        .slidingTo(segments.getOrNull(chosenIndex))
    },
  ) { measurables, constraints ->
    val segmentPlaceables = measureSegments(measurables.drop(1), width, constraints)
    val spans = computeSpans(segmentPlaceables)
    val totalWidth = maxOf(spans.lastOrNull()?.end ?: 0, constraints.minWidth)
    val rowHeight = segmentPlaceables.maxOfOrNull { it.height } ?: 0
    val pillHeight = drawnSegmentHeight(segmentPlaceables, rowHeight)
    val chosenSpan = spans.getOrNull(chosenIndex)
    val pillSpan = pillSlide.spanOr(chosenSpan) ?: HorizontalSpan(0, 0)
    val pill = measurables.first().measure(Constraints.fixed(pillSpan.width.coerceIn(0, totalWidth), pillHeight))
    val chosenLines = chosenSpan?.let {
      mapOf<AlignmentLine, Int>(ChosenStart to it.start, ChosenEnd to it.end)
    }
    layout(totalWidth, rowHeight, chosenLines.orEmpty()) {
      if (pill.width > 0) pill.placeRelative(pillSpan.start, (rowHeight - pillHeight) / 2)
      segmentPlaceables.forEachIndexed { index, placeable ->
        placeable.placeRelative(spans[index].start, (rowHeight - placeable.height) / 2)
      }
    }
  }
}

private fun computeSpans(placeables: List<Placeable>): List<HorizontalSpan> = buildList(placeables.size) {
  var x = 0
  placeables.forEach { placeable ->
    add(HorizontalSpan(x, placeable.width))
    x += placeable.width
  }
}

private fun drawnSegmentHeight(placeables: List<Placeable>, rowHeight: Int): Int =
  placeables.maxOfOrNull { placeable ->
    val top = placeable[DrawnTop]
    val bottom = placeable[DrawnBottom]
    if (top != AlignmentLine.Unspecified && bottom != AlignmentLine.Unspecified) {
      (bottom - top).coerceAtLeast(0)
    } else {
      0
    }
  }?.coerceIn(0, rowHeight) ?: 0

private fun measureSegments(
  measurables: List<Measurable>,
  width: SegmentWidth,
  constraints: Constraints,
): List<Placeable> = when (width) {
  SegmentWidth.Filling -> if (constraints.hasBoundedWidth && measurables.isNotEmpty()) {
    val base = constraints.maxWidth / measurables.size
    val extra = constraints.maxWidth - base * measurables.size
    measurables.mapIndexed { index, measurable ->
      val w = if (index == measurables.lastIndex) base + extra else base
      measurable.measure(Constraints(minWidth = w, maxWidth = w, maxHeight = constraints.maxHeight))
    }
  } else {
    val childConstraints = Constraints(maxHeight = constraints.maxHeight)
    measurables.map { it.measure(childConstraints) }
  }
  SegmentWidth.Scrolling -> {
    val childConstraints = Constraints(maxHeight = constraints.maxHeight)
    measurables.map { it.measure(childConstraints) }
  }
  SegmentWidth.FillingWhereItFits -> {
    val naturals = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
    val widths = spreadWidths(naturals, constraints.minWidth)
    measurables.zip(widths) { measurable, w ->
      measurable.measure(Constraints(minWidth = w, maxWidth = w, maxHeight = constraints.maxHeight))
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

internal fun scrollTargetForSpan(
  desired: HorizontalSpan,
  segment: HorizontalSpan,
  viewport: HorizontalSpan,
  maxScroll: Int,
): Int? {
  val rawTarget = when {
    viewport.width <= 0 || maxScroll <= 0 -> null
    desired.width > viewport.width -> when {
      segment.start >= viewport.start && segment.end <= viewport.end -> null
      segment.width > viewport.width || segment.start < viewport.start -> segment.start
      else -> segment.end - viewport.width
    }
    desired.start < viewport.start -> desired.start
    desired.end > viewport.end -> desired.end - viewport.width
    else -> null
  }
  return rawTarget?.coerceIn(0, maxScroll)?.takeIf { it != viewport.start }
}

@Composable
private fun SegmentView(
  segment: Segment<*>,
  chosen: Boolean,
  enabled: Boolean,
  shape: RoundedCornerShape,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val targetColor = (if (chosen) colors.text else colors.textMuted).disabledUnless(enabled)
  val textColor by animateColorAsState(
    targetValue = targetColor,
    animationSpec = if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.effects.fast.spec(),
    label = "segment-label-color",
  )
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
      .minimumInteractiveComponentSize(),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier
        .heightIn(min = SegmentMinHeight)
        .padding(horizontal = GlorianaTheme.spacing.s12)
        .layout { measurable, constraints ->
          val placeable = measurable.measure(constraints)
          layout(
            placeable.width,
            placeable.height,
            alignmentLines = mapOf(DrawnTop to 0, DrawnBottom to placeable.height),
          ) {
            placeable.place(0, 0)
          }
        },
      contentAlignment = Alignment.Center,
    ) {
      SegmentLabel(segment, textColor, enabled)
    }
  }
}
