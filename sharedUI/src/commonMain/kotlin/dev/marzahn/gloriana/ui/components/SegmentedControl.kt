package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateLookColor
import kotlin.math.roundToInt

private val TrackInset = ElizabethTokens.segmentInset
private val SegmentRadius = ElizabethTokens.segmentRadius
private val NotchWidth = ElizabethTokens.iconInline
private val NotchHeight = ElizabethTokens.focusWidth
private val NotchBottomOffset = ElizabethTokens.focusOffset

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
  val reveal = rememberChoiceReveal<T>(scroll)
  Box(
    with(reveal) { modifier.fillMaxWidth().horizontalScroll(scroll).revealing(segments, chosenIndex) },
    propagateMinConstraints = width == SegmentWidth.FillingWhereItFits,
  ) {
    SegmentedTrack(segments, chosenIndex, enabled, onSelect, width, Modifier.padding(horizontal = edgePadding))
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
  val sources = remember(segments.size) { List(segments.size) { MutableInteractionSource() } }
  val pressed = sources.map { source -> key(source) { source.collectIsPressedAsState().value } }
  val pillSlide = rememberPillSlide<T>()
  Layout(
    content = {
      SegmentIndicator(pillSlide, pressed = enabled && pressed.getOrElse(chosenIndex) { false })
      segments.forEachIndexed { index, segment ->
        SegmentView(
          segment = segment,
          chosen = index == chosenIndex,
          trackEnabled = enabled,
          pressed = pressed[index],
          interactionSource = sources[index],
          onClick = { onSelect(segment.value) },
        )
      }
    },
    modifier = with(pillSlide) {
      modifier
        .fadeWhenDisabled(enabled)
        .selectableGroup()
        .background(GlorianaTheme.colors.scheme.containerHigh, GlorianaTheme.shapes.medium)
        .padding(TrackInset)
        .slidingTo(segments.getOrNull(chosenIndex))
    },
  ) { measurables, constraints ->
    val segmentPlaceables = measureSegments(measurables.drop(1), width, constraints)
    val spans = computeSpans(segmentPlaceables)
    val totalWidth = maxOf(spans.lastOrNull()?.end ?: 0, constraints.minWidth)
    val rowHeight = segmentPlaceables.maxOfOrNull { it.height } ?: 0
    val chosenSpan = spans.getOrNull(chosenIndex)
    val pillSpan = pillSlide.spanOr(chosenSpan) ?: HorizontalSpan(0, 0)
    val pill = measurables.first().measure(Constraints.fixed(pillSpan.width.coerceIn(0, totalWidth), rowHeight))
    val chosenLines = chosenSpan?.let {
      mapOf<AlignmentLine, Int>(ChosenStart to it.start, ChosenEnd to it.end)
    }
    layout(totalWidth, rowHeight, chosenLines.orEmpty()) {
      if (pill.width > 0) pill.placeRelative(pillSpan.start, 0)
      segmentPlaceables.forEachIndexed { index, placeable ->
        placeable.placeRelative(spans[index].start, (rowHeight - placeable.height) / 2)
      }
    }
  }
}

@Composable
private fun animateSegmentShape(pressed: Boolean): RoundedCornerShape {
  val radius by animateDpAsState(
    targetValue = if (pressed) GlorianaTheme.shapes.tagRadius else SegmentRadius,
    animationSpec = spatialFastSpec(),
    label = "segment-radius",
  )
  return RoundedCornerShape(radius)
}

@Composable
private fun SegmentIndicator(slide: PillSlide<*>, pressed: Boolean) {
  Box(
    Modifier.background(GlorianaTheme.colors.scheme.containerBright, animateSegmentShape(pressed)),
    contentAlignment = Alignment.BottomCenter,
  ) {
    Box(
      Modifier
        .padding(bottom = NotchBottomOffset)
        .layout { measurable, _ ->
          val width = (NotchWidth.toPx() * slide.notchStretch).roundToInt()
          val notch = measurable.measure(Constraints.fixed(width, NotchHeight.roundToPx()))
          layout(notch.width, notch.height) { notch.place(0, 0) }
        }
        .background(GlorianaTheme.colors.accent, GlorianaTheme.shapes.pill),
    )
  }
}

private fun computeSpans(placeables: List<Placeable>): List<HorizontalSpan> = buildList(placeables.size) {
  var x = 0
  placeables.forEach { placeable ->
    add(HorizontalSpan(x, placeable.width))
    x += placeable.width
  }
}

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
  trackEnabled: Boolean,
  pressed: Boolean,
  interactionSource: MutableInteractionSource,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val enabled = trackEnabled && segment.enabled
  val colors = GlorianaTheme.colors
  val textColor by animateLookColor(
    target = if (chosen) colors.text else colors.textMuted,
    label = "segment-label-color",
  )
  CompositionLocalProvider(LocalContentColor provides textColor) {
    Box(
      modifier
        .fadeWhenDisabled(!trackEnabled || segment.enabled)
        .selectable(
          chosen,
          enabled = enabled,
          role = Role.Tab,
          interactionSource = interactionSource,
          indication = GlorianaIndication(animateSegmentShape(enabled && pressed)),
          onClick = onClick,
        )
        .heightIn(min = GlorianaTheme.widthClass.controlTarget)
        .padding(horizontal = GlorianaTheme.spacing.s12),
      contentAlignment = Alignment.Center,
    ) {
      SegmentLabel(segment, textColor)
    }
  }
}
