package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.slider_not_sent
import dev.marzahn.gloriana.ui.resources.slider_out_of_range
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.disabledUnless
import dev.marzahn.gloriana.ui.theme.withTabularFigures
import org.jetbrains.compose.resources.stringResource

private val ValueBoxWidth = 56.dp
private val ValueBoxHeight = 32.dp
private val ValueBoxShape = RoundedCornerShape(10.dp)
private val ValueBoxOutline = 2.dp
private val TrackHeight = 40.dp

sealed interface SliderState {
  val value: Double?

  data object NotSent : SliderState {
    override val value: Double? get() = null
  }

  data class Set(override val value: Double) : SliderState

  data class OutOfRange(override val value: Double) : SliderState

  companion object {
    fun of(value: Double?, scale: SliderScale): SliderState = when {
      value == null -> NotSent
      scale.holds(value) -> Set(value)
      else -> OutOfRange(value)
    }
  }
}

@Composable
fun GlorianaSlider(
  name: String,
  hint: String?,
  value: Double?,
  scale: SliderScale,
  rangeText: String,
  shown: @Composable (Double) -> String,
  onChange: (Double?) -> Unit,
  modifier: Modifier = Modifier,
  trackModifier: Modifier = Modifier,
  error: String? = null,
  enabled: Boolean = true,
) {
  val state = SliderState.of(value, scale)
  val notSent = stringResource(Res.string.slider_not_sent)
  val boxText = state.value?.let { shown(it) } ?: notSent
  val spoken = when (state) {
    is SliderState.OutOfRange -> stringResource(Res.string.slider_out_of_range, boxText)
    else -> boxText
  }
  val currentValue by rememberUpdatedState(value)
  val currentOnChange by rememberUpdatedState(onChange)
  fun emit(next: Double?) {
    if (next != currentValue) currentOnChange(next)
  }
  Column(
    modifier.semantics(mergeDescendants = true) {
      contentDescription = "$name, $rangeText"
      stateDescription = spoken
      progressBarRangeInfo = ProgressBarRangeInfo(
        current = scale.position(value).toFloat(),
        range = scale.range.start.toFloat()..scale.range.endInclusive.toFloat(),
        steps = scale.stepsBetweenEnds,
      )
      if (error != null) error(error)
      if (enabled) {
        setProgress { target ->
          emit(if (target < scale.range.start) null else scale.snapped(target.toDouble()))
          true
        }
      } else {
        disabled()
      }
    },
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12),
    ) {
      Column(Modifier.weight(1f)) {
        Text(
          name,
          style = GlorianaTheme.type.material.bodyLarge,
          color = GlorianaTheme.colors.text.disabledUnless(enabled),
        )
        FieldNote(hint?.let(::AnnotatedString), error)
      }
      ValueBox(boxText, state, enabled)
    }
    SliderTrack(state, scale, enabled, ::emit, trackModifier)
  }
}

private fun SliderScale.position(value: Double?): Double = value?.coerceIn(range) ?: range.start

@Composable
private fun ValueBox(text: String, state: SliderState, enabled: Boolean) {
  val colors = GlorianaTheme.colors
  val textColor = when (state) {
    SliderState.NotSent -> colors.textSubtle
    is SliderState.Set -> colors.text
    is SliderState.OutOfRange -> colors.dangerText
  }
  val outline = if (state is SliderState.OutOfRange) {
    Modifier.border(ValueBoxOutline, colors.dangerText, ValueBoxShape)
  } else {
    Modifier
  }
  Box(
    Modifier
      .widthIn(min = ValueBoxWidth)
      .height(ValueBoxHeight)
      .background(colors.surface2, ValueBoxShape)
      .then(outline)
      .padding(horizontal = GlorianaTheme.spacing.s8),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text,
      style = GlorianaTheme.type.material.labelLarge.withTabularFigures(),
      color = textColor.disabledUnless(enabled),
      maxLines = 1,
    )
  }
}

@Composable
private fun SliderTrack(
  state: SliderState,
  scale: SliderScale,
  enabled: Boolean,
  onChange: (Double?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val focused by interactionSource.collectIsFocusedAsState()
  val colors = GlorianaTheme.colors
  val currentState by rememberUpdatedState(state)
  Canvas(
    modifier
      .fillMaxWidth()
      .height(TrackHeight)
      .onKeyEvent { event -> enabled && event.moved(scale, currentState, onChange) }
      .focusable(enabled, interactionSource)
      .pointerInput(enabled, scale) {
        if (!enabled) return@pointerInput
        detectTapGestures { offset -> onChange(TrackGeometry(this, size.width.toFloat()).valueAt(offset.x, scale)) }
      }
      .pointerInput(enabled, scale) {
        if (!enabled) return@pointerInput
        fun valueAt(x: Float) = TrackGeometry(this, size.width.toFloat()).valueAt(x, scale)
        detectHorizontalDragGestures(
          onDragStart = { offset -> onChange(valueAt(offset.x)) },
          onHorizontalDrag = { change, _ -> onChange(valueAt(change.position.x)) },
        )
      },
  ) {
    drawTrack(TrackGeometry(this, size.width), state, scale, TrackColors.of(colors, enabled), focused)
  }
}

private fun KeyEvent.moved(scale: SliderScale, state: SliderState, onChange: (Double?) -> Unit): Boolean {
  val move = key.sliderMove?.takeIf { type == KeyEventType.KeyDown } ?: return false
  onChange(scale.moved(state.value, move))
  return true
}

private val Key.sliderMove: SliderMove?
  get() = when (this) {
    Key.DirectionRight -> SliderMove.StepUp
    Key.DirectionLeft -> SliderMove.StepDown
    Key.PageUp -> SliderMove.PageUp
    Key.PageDown -> SliderMove.PageDown
    Key.MoveHome -> SliderMove.ToNotSent
    Key.MoveEnd -> SliderMove.ToTop
    else -> null
  }

private class TrackGeometry(density: Density, val width: Float) {
  val thumbRadius = with(density) { 10.dp.toPx() }
  val trackHeight = with(density) { 6.dp.toPx() }
  val stopWidth = with(density) { 20.dp.toPx() }
  val rangeStart = stopWidth + with(density) { 4.dp.toPx() }
  val thumbRing = with(density) { 3.dp.toPx() }
  val hollowRing = with(density) { 2.dp.toPx() }
  val focusRing = with(density) { 2.dp.toPx() }
  val focusGap = with(density) { 2.dp.toPx() }
  private val lowestCentre = rangeStart + thumbRadius
  private val highestCentre = width - thumbRadius

  fun centreOf(fraction: Float): Float = lowestCentre + fraction * (highestCentre - lowestCentre)

  fun valueAt(x: Float, scale: SliderScale): Double? =
    if (x < rangeStart) null else scale.atFraction((x - lowestCentre) / (highestCentre - lowestCentre))
}

private class TrackColors(
  val rest: Color,
  val active: Color,
  val ring: Color,
  val hollowRing: Color,
  val muted: Color,
  val focus: Color,
) {
  companion object {
    fun of(colors: LookColors, enabled: Boolean) = TrackColors(
      rest = colors.surface3.disabledUnless(enabled),
      active = colors.accent.disabledUnless(enabled),
      ring = colors.raised,
      hollowRing = colors.borderStrong.disabledUnless(enabled),
      muted = colors.textSubtle.disabledUnless(enabled),
      focus = colors.accentRing,
    )
  }
}

private fun DrawScope.drawTrack(
  geometry: TrackGeometry,
  state: SliderState,
  scale: SliderScale,
  colors: TrackColors,
  focused: Boolean,
) {
  val middle = size.height / 2
  val corner = CornerRadius(geometry.trackHeight / 2)
  fun bar(from: Float, to: Float, color: Color) = drawRoundRect(
    color,
    topLeft = Offset(from, middle - geometry.trackHeight / 2),
    size = Size(to - from, geometry.trackHeight),
    cornerRadius = corner,
  )
  bar(0f, geometry.stopWidth, colors.rest)
  bar(geometry.rangeStart, geometry.width, colors.rest)
  val thumbX = state.value?.let { geometry.centreOf(scale.fraction(it)) } ?: (geometry.stopWidth / 2)
  val thumb = Offset(thumbX, middle)
  if (state is SliderState.Set) bar(geometry.rangeStart, thumb.x, colors.active)
  if (focused) {
    val focusRadius = geometry.thumbRadius + geometry.thumbRing + geometry.focusGap
    drawCircle(colors.focus, focusRadius, thumb, style = Stroke(geometry.focusRing))
  }
  when (state) {
    SliderState.NotSent -> {
      drawCircle(colors.ring, geometry.thumbRadius, thumb)
      val ringRadius = geometry.thumbRadius - geometry.hollowRing / 2
      drawCircle(colors.hollowRing, ringRadius, thumb, style = Stroke(geometry.hollowRing))
    }
    is SliderState.Set -> solidThumb(geometry, thumb, colors.active, colors.ring)
    is SliderState.OutOfRange -> solidThumb(geometry, thumb, colors.muted, colors.ring)
  }
}

private fun DrawScope.solidThumb(geometry: TrackGeometry, centre: Offset, fill: Color, ring: Color) {
  drawCircle(ring, geometry.thumbRadius + geometry.thumbRing, centre)
  drawCircle(fill, geometry.thumbRadius, centre)
}
