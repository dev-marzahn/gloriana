package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookMotion
import dev.marzahn.gloriana.ui.theme.disabledUnless
import dev.marzahn.gloriana.ui.theme.lookShadow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val TrackInset = 3.dp
private val SegmentMinHeight = 30.dp
private val NeighbourPeek = 32.dp
private val DrawnTop = HorizontalAlignmentLine(::minOf)
private val DrawnBottom = HorizontalAlignmentLine(::maxOf)

class Segment<T>(val value: T, val label: String, val enabled: Boolean = true)

enum class SegmentWidth { Scrolling, Filling, FillingWhereItFits }

internal data class HorizontalSpan(val start: Int, val width: Int) {
  val end: Int get() = start + width
}

private data class MeasuredTrack(
  val spans: List<HorizontalSpan>,
  val contentWidth: Int,
  val contentOffsetPx: Int,
)

private data class TrackSnapshot(
  val spans: List<HorizontalSpan>,
  val contentWidth: Int,
  val contentOffsetPx: Int,
  val viewportWidth: Int,
)

private interface TrackScrollDriver {
  fun viewportWidth(measuredWidth: Int): Int
  fun snapInitial(snapshot: TrackSnapshot, selectedIndex: Int)
  suspend fun snapTo(snapshot: TrackSnapshot, selectedIndex: Int)
  suspend fun animateTo(snapshot: TrackSnapshot, selectedIndex: Int, spec: AnimationSpec<Float>)
}

private object NoOpScrollDriver : TrackScrollDriver {
  override fun viewportWidth(measuredWidth: Int): Int = measuredWidth
  override fun snapInitial(snapshot: TrackSnapshot, selectedIndex: Int) = Unit
  override suspend fun snapTo(snapshot: TrackSnapshot, selectedIndex: Int) = Unit
  override suspend fun animateTo(snapshot: TrackSnapshot, selectedIndex: Int, spec: AnimationSpec<Float>) = Unit
}

private class StateScrollDriver(
  private val scroll: ScrollState,
  private val peekPx: Int,
) : TrackScrollDriver {
  private var initialSnapApplied = false

  override fun viewportWidth(measuredWidth: Int): Int = scroll.viewportSize

  override fun snapInitial(snapshot: TrackSnapshot, selectedIndex: Int) {
    if (initialSnapApplied) return
    initialSnapApplied = true
    val target = targetFor(snapshot, selectedIndex) ?: return
    scroll.dispatchRawDelta((target - scroll.value).toFloat())
  }

  override suspend fun snapTo(snapshot: TrackSnapshot, selectedIndex: Int) {
    val target = targetFor(snapshot, selectedIndex) ?: return
    scroll.scrollTo(target)
  }

  override suspend fun animateTo(snapshot: TrackSnapshot, selectedIndex: Int, spec: AnimationSpec<Float>) {
    val target = targetFor(snapshot, selectedIndex) ?: return
    scroll.animateScrollTo(target, spec)
  }

  private fun targetFor(snapshot: TrackSnapshot, selectedIndex: Int): Int? {
    if (selectedIndex !in snapshot.spans.indices) return null
    val raw = snapshot.spans[selectedIndex]
    val segment = HorizontalSpan(snapshot.contentOffsetPx + raw.start, raw.width)
    val desiredStart = if (selectedIndex == 0) 0 else (segment.start - peekPx).coerceAtLeast(0)
    val desiredEnd = if (selectedIndex == snapshot.spans.lastIndex) {
      snapshot.contentWidth
    } else {
      (segment.end + peekPx).coerceAtMost(snapshot.contentWidth)
    }
    return scrollTargetForSpan(
      desired = HorizontalSpan(desiredStart, desiredEnd - desiredStart),
      segment = segment,
      viewport = HorizontalSpan(scroll.value, snapshot.viewportWidth),
      maxScroll = (snapshot.contentWidth - snapshot.viewportWidth).coerceAtLeast(0),
    )
  }
}

private sealed interface PillState<out T> {
  data object Unplaced : PillState<Nothing>
  data class Placed<T>(val selected: T) : PillState<T>
}

private class PillMotion<T>(
  val left: Animatable<Float, AnimationVector1D> = Animatable(0f),
  val width: Animatable<Float, AnimationVector1D> = Animatable(0f),
) {
  var shown: PillState<T> by mutableStateOf(PillState.Unplaced)
    private set

  fun currentSpan(fallback: HorizontalSpan?): HorizontalSpan? = when (shown) {
    PillState.Unplaced -> fallback
    is PillState.Placed -> HorizontalSpan(left.value.roundToInt(), width.value.roundToInt().coerceAtLeast(0))
  }

  suspend fun snapTo(selected: T, span: HorizontalSpan) {
    left.snapTo(span.start.toFloat())
    width.snapTo(span.width.toFloat())
    shown = PillState.Placed(selected)
  }

  suspend fun slideTo(
    selected: T,
    selectedIndex: Int,
    snapshot: TrackSnapshot,
    motion: LookMotion,
    scrollDriver: TrackScrollDriver,
  ) {
    val span = snapshot.spans[selectedIndex]
    shown = PillState.Placed(selected)
    coroutineScope {
      launch { left.animateTo(span.start.toFloat(), motion.spatial.fast.spec()) }
      launch { width.animateTo(span.width.toFloat(), motion.spatial.fast.spec()) }
      launch { scrollDriver.animateTo(snapshot, selectedIndex, motion.spatial.default.specWithoutOvershoot()) }
    }
  }

  suspend fun sync(
    selected: T,
    selectedIndex: Int,
    snapshot: TrackSnapshot,
    scrollDriver: TrackScrollDriver,
    motion: LookMotion,
    reducedMotion: Boolean,
  ) {
    val previous = shown
    when {
      previous is PillState.Unplaced || previous == PillState.Placed(selected) || reducedMotion -> {
        snapTo(selected, snapshot.spans[selectedIndex])
        scrollDriver.snapTo(snapshot, selectedIndex)
      }
      else -> slideTo(selected, selectedIndex, snapshot, motion, scrollDriver)
    }
  }
}

private class TrackState<T> {
  private var measured: MeasuredTrack? = null
  private val _snapshots = MutableStateFlow<TrackSnapshot?>(null)
  val snapshots: StateFlow<TrackSnapshot?> get() = _snapshots
  private val pill = PillMotion<T>()

  fun currentPillSpan(selectedIndex: Int): HorizontalSpan? =
    pill.currentSpan(measured?.spans?.getOrNull(selectedIndex))

  fun recordTrack(spans: List<HorizontalSpan>, contentWidth: Int, contentOffsetPx: Int) {
    measured = MeasuredTrack(spans, contentWidth, contentOffsetPx)
  }

  fun publishModifier(
    segmentCount: Int,
    selectedIndex: Int,
    scrollDriver: TrackScrollDriver,
  ): Modifier = Modifier.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
      publish(scrollDriver.viewportWidth(placeable.width), segmentCount, selectedIndex, scrollDriver)
      placeable.place(0, 0)
    }
  }

  private fun publish(
    viewportWidth: Int,
    expectedCount: Int,
    selectedIndex: Int,
    scrollDriver: TrackScrollDriver,
  ) {
    val track = measured ?: return
    if (viewportWidth <= 0 || track.spans.size != expectedCount) return
    val snapshot = TrackSnapshot(track.spans, track.contentWidth, track.contentOffsetPx, viewportWidth)
    scrollDriver.snapInitial(snapshot, selectedIndex)
    _snapshots.value = snapshot
  }

  suspend fun sync(
    selected: T,
    selectedIndex: Int,
    snapshot: TrackSnapshot,
    scrollDriver: TrackScrollDriver,
    motion: LookMotion,
    reducedMotion: Boolean,
  ) {
    pill.sync(selected, selectedIndex, snapshot, scrollDriver, motion, reducedMotion)
  }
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
  when (width) {
    SegmentWidth.Filling -> FixedSegmentedControl(segments, selected, onSelect, enabled, modifier.fillMaxWidth())
    SegmentWidth.Scrolling -> ScrollingSegmentedControl(
      segments = segments,
      selected = selected,
      onSelect = onSelect,
      fillWhereItFits = false,
      enabled = enabled,
      scroll = scrollState ?: rememberScrollState(),
      edgePadding = edgePadding,
      modifier = modifier,
    )
    SegmentWidth.FillingWhereItFits -> ScrollingSegmentedControl(
      segments = segments,
      selected = selected,
      onSelect = onSelect,
      fillWhereItFits = true,
      enabled = enabled,
      scroll = scrollState ?: rememberScrollState(),
      edgePadding = edgePadding,
      modifier = modifier,
    )
  }
}

@Composable
private fun <T> FixedSegmentedControl(
  segments: List<Segment<T>>,
  selected: T,
  onSelect: (T) -> Unit,
  enabled: Boolean,
  modifier: Modifier = Modifier,
) {
  val state = remember { TrackState<T>() }
  val selectedIndex = segments.indexOfFirst { it.value == selected }
  SyncPillAndScroll(selected, selectedIndex, segments.size, state, NoOpScrollDriver)
  SegmentedTrack(
    segments = segments,
    selectedIndex = selectedIndex,
    enabled = enabled,
    onSelect = onSelect,
    width = SegmentWidth.Filling,
    state = state,
    edgePadding = 0.dp,
    modifier = modifier.then(state.publishModifier(segments.size, selectedIndex, NoOpScrollDriver)),
  )
}

@Composable
private fun <T> ScrollingSegmentedControl(
  segments: List<Segment<T>>,
  selected: T,
  onSelect: (T) -> Unit,
  fillWhereItFits: Boolean,
  enabled: Boolean,
  scroll: ScrollState,
  edgePadding: Dp,
  modifier: Modifier = Modifier,
) {
  val state = remember { TrackState<T>() }
  val selectedIndex = segments.indexOfFirst { it.value == selected }
  val peekPx = with(LocalDensity.current) { NeighbourPeek.roundToPx() }
  val scrollDriver = remember(scroll, peekPx) { StateScrollDriver(scroll, peekPx) }
  SyncPillAndScroll(selected, selectedIndex, segments.size, state, scrollDriver)
  val scrollModifier = Modifier
    .fillMaxWidth()
    .then(state.publishModifier(segments.size, selectedIndex, scrollDriver))
    .horizontalScroll(scroll)
  Box(modifier.then(scrollModifier), propagateMinConstraints = fillWhereItFits) {
    SegmentedTrack(
      segments = segments,
      selectedIndex = selectedIndex,
      enabled = enabled,
      onSelect = onSelect,
      width = if (fillWhereItFits) SegmentWidth.FillingWhereItFits else SegmentWidth.Scrolling,
      state = state,
      edgePadding = edgePadding,
    )
  }
}

@Composable
private fun <T> SyncPillAndScroll(
  selected: T,
  selectedIndex: Int,
  segmentCount: Int,
  state: TrackState<T>,
  scrollDriver: TrackScrollDriver,
) {
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  LaunchedEffect(selected, selectedIndex, segmentCount, scrollDriver, reducedMotion) {
    if (selectedIndex !in 0 until segmentCount) return@LaunchedEffect
    state.snapshots.filterNotNull().collectLatest { snapshot ->
      if (snapshot.spans.size != segmentCount) return@collectLatest
      state.sync(selected, selectedIndex, snapshot, scrollDriver, motion, reducedMotion)
    }
  }
}

@Composable
private fun <T> SegmentedTrack(
  segments: List<Segment<T>>,
  selectedIndex: Int,
  enabled: Boolean,
  onSelect: (T) -> Unit,
  width: SegmentWidth,
  state: TrackState<T>,
  edgePadding: Dp,
  modifier: Modifier = Modifier,
) {
  val pillShape = RoundedCornerShape(GlorianaTheme.shapes.controlRadius - TrackInset)
  Layout(
    content = {
      Box(
        Modifier
          .layout { measurable, constraints ->
            val span = state.currentPillSpan(selectedIndex)
            val pillWidth = span?.width?.let { w ->
              if (constraints.hasBoundedWidth) w.coerceIn(0, constraints.maxWidth) else w.coerceAtLeast(0)
            } ?: 0
            val pillHeight = if (pillWidth > 0 && constraints.hasBoundedHeight) constraints.maxHeight else 0
            val placeable = measurable.measure(Constraints.fixed(pillWidth, pillHeight))
            val outerWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else pillWidth
            val outerHeight = if (constraints.hasBoundedHeight) constraints.maxHeight else pillHeight
            layout(outerWidth, outerHeight) {
              if (span != null && pillWidth > 0) placeable.placeRelative(span.start, 0)
            }
          }
          .lookShadow(GlorianaTheme.shadows.soft, pillShape)
          .background(GlorianaTheme.colors.raised, pillShape),
      )
      segments.forEachIndexed { index, segment ->
        SegmentView(
          segment = segment,
          chosen = index == selectedIndex,
          enabled = enabled && segment.enabled,
          shape = pillShape,
          onClick = { onSelect(segment.value) },
        )
      }
    },
    modifier = modifier
      .padding(horizontal = edgePadding)
      .selectableGroup()
      .background(GlorianaTheme.colors.surface2, GlorianaTheme.shapes.control)
      .padding(TrackInset),
  ) { measurables, constraints ->
    val segmentPlaceables = measureSegments(measurables.drop(1), width, constraints)
    val spans = computeSpans(segmentPlaceables)
    val totalWidth = maxOf(spans.lastOrNull()?.end ?: 0, constraints.minWidth)
    val rowHeight = segmentPlaceables.maxOfOrNull { it.height } ?: 0
    val pillHeight = drawnSegmentHeight(segmentPlaceables, rowHeight)
    val contentOffsetPx = edgePadding.roundToPx() + TrackInset.roundToPx()
    state.recordTrack(spans, totalWidth + 2 * contentOffsetPx, contentOffsetPx)
    val pillContainer = measurables.first().measure(Constraints.fixed(totalWidth, pillHeight))
    layout(totalWidth, rowHeight) {
      pillContainer.placeRelative(0, (rowHeight - pillHeight) / 2)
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
      Text(
        segment.label,
        style = GlorianaTheme.type.material.labelLarge,
        color = textColor,
        maxLines = 1,
      )
    }
  }
}
