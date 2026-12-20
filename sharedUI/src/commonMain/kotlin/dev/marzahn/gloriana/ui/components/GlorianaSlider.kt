package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.slider_not_sent
import dev.marzahn.gloriana.ui.resources.slider_out_of_range
import dev.marzahn.gloriana.ui.resources.slider_unset
import dev.marzahn.gloriana.ui.resources.slider_unset_action
import dev.marzahn.gloriana.ui.resources.slider_unset_value
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.LookSizes
import dev.marzahn.gloriana.ui.theme.LookStates
import dev.marzahn.gloriana.ui.theme.disabledUnless
import dev.marzahn.gloriana.ui.theme.withTabularFigures
import kotlin.math.abs
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private val UnsetButtonSize = ElizabethTokens.targetDense
private val UnsetBoxGap = ElizabethTokens.space4
private val ValueBoxHeight = ElizabethTokens.targetDense
private const val BUBBLE_REST_SCALE = 0.8f

internal const val SLIDER_VALUE_BOX_TAG = "slider-value-box"
internal const val SLIDER_VALUE_INDICATOR_TAG = "slider-value-indicator"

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
  val unsetValue = stringResource(Res.string.slider_unset_value)
  val unsetAction = stringResource(Res.string.slider_unset_action)
  val boxText = state.value?.let { shown(it) } ?: unsetValue
  val spoken = when (state) {
    is SliderState.NotSent -> notSent
    is SliderState.OutOfRange -> stringResource(Res.string.slider_out_of_range, boxText)
    is SliderState.Set -> boxText
  }
  val trackFocus = remember { FocusRequester() }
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
        current = (value?.coerceIn(scale.range) ?: scale.range.start).toFloat(),
        range = scale.range.start.toFloat()..scale.range.endInclusive.toFloat(),
        steps = scale.stepsBetweenEnds,
      )
      if (error != null) error(error)
      if (enabled) {
        setProgress { target ->
          emit(scale.snapped(target.toDouble()))
          true
        }
        if (state !is SliderState.NotSent) {
          customActions = listOf(
            CustomAccessibilityAction(unsetAction) {
              emit(null)
              true
            },
          )
        }
      } else {
        disabled()
      }
    },
  ) {
    SliderHeader(
      name = name,
      hint = hint,
      error = error,
      boxText = boxText,
      notSent = notSent,
      state = state,
      enabled = enabled,
      onUnset = {
        emit(null)
        trackFocus.requestFocus()
      },
    )
    SliderTrack(state, scale, boxText, enabled, ::emit, trackModifier.focusRequester(trackFocus))
    SliderBounds(scale, shown, state, notSent, enabled)
  }
}

@Composable
private fun SliderBounds(
  scale: SliderScale,
  shown: @Composable (Double) -> String,
  state: SliderState,
  notSent: String,
  enabled: Boolean,
) {
  val boundColor = GlorianaTheme.colors.textMuted.disabledUnless(enabled)
  val boundStyle = GlorianaTheme.type.material.bodySmall
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(shown(scale.range.start), style = boundStyle, color = boundColor)
    if (state is SliderState.NotSent) Text(notSent, style = boundStyle, color = boundColor)
    Text(shown(scale.range.endInclusive), style = boundStyle, color = boundColor)
  }
}

@Composable
private fun SliderHeader(
  name: String,
  hint: String?,
  error: String?,
  boxText: String,
  notSent: String,
  state: SliderState,
  enabled: Boolean,
  onUnset: () -> Unit,
) {
  val widthClass = GlorianaTheme.widthClass
  val spacing = GlorianaTheme.spacing
  val slotSize = widthClass.targetBox(UnsetButtonSize)
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(
        name,
        style = GlorianaTheme.type.material.labelMedium,
        color = GlorianaTheme.colors.text.disabledUnless(enabled),
      )
      FieldNote(hint?.let(::AnnotatedString), error, enabled = enabled)
    }
    Spacer(Modifier.width(widthClass.gapPast(UnsetButtonSize, spacing.s12)))
    Box(Modifier.size(slotSize), contentAlignment = Alignment.Center) {
      if (state !is SliderState.NotSent) {
        val unsetLabel = stringResource(Res.string.slider_unset, name)
        GlorianaTooltip(unsetLabel) {
          GlorianaIconButton(Res.drawable.ic_close, unsetLabel, onUnset, enabled = enabled, size = UnsetButtonSize)
        }
      }
    }
    Spacer(Modifier.width(widthClass.gapPast(UnsetButtonSize, UnsetBoxGap)))
    ValueBox(boxText, notSent, state, error != null, enabled)
  }
}

@Composable
private fun ValueBox(text: String, notSent: String, state: SliderState, hasError: Boolean, enabled: Boolean) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val style = GlorianaTheme.type.material.labelLarge.withTabularFigures()
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val minWidth = remember(notSent, style, density) {
    with(density) { measurer.measure(notSent, style).size.width.toDp() } + spacing.s12 * 2
  }
  val invalid = hasError || state is SliderState.OutOfRange
  val fill = when {
    !enabled -> colors.surface2
    invalid -> colors.dangerContainer
    else -> colors.surface3
  }
  val textColor = when {
    invalid -> colors.onDangerContainer
    state is SliderState.NotSent -> colors.textSubtle
    else -> colors.text
  }
  Box(
    Modifier
      .testTag(SLIDER_VALUE_BOX_TAG)
      .widthIn(min = minWidth)
      .height(ValueBoxHeight)
      .background(fill, GlorianaTheme.shapes.control)
      .padding(horizontal = spacing.s12),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text,
      style = style,
      color = textColor.disabledUnless(enabled),
      maxLines = 1,
    )
  }
}

@Composable
private fun SliderTrack(
  state: SliderState,
  scale: SliderScale,
  valueText: String,
  enabled: Boolean,
  onChange: (Double?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val focused by interactionSource.collectIsFocusedAsState()
  val colors = GlorianaTheme.colors
  val sizes = GlorianaTheme.sizes
  val states = GlorianaTheme.states
  val dense = GlorianaTheme.widthClass.pointerDense
  val reduced = GlorianaTheme.reducedMotion
  val currentState by rememberUpdatedState(state)
  val density = LocalDensity.current
  var pressed by remember { mutableStateOf(false) }
  var dragging by remember { mutableStateOf(false) }
  var trackWidthPx by remember { mutableFloatStateOf(0f) }
  val geometry = remember(density, trackWidthPx, sizes, dense) {
    TrackGeometry(density, trackWidthPx, sizes, dense)
  }
  val currentGeometry by rememberUpdatedState(geometry)
  val displayFraction = rememberSliderFraction(state, scale, dragging, reduced)
  val handleWidth by animateDpAsState(
    targetValue = if (pressed && enabled) sizes.sliderHandlePressedWidth else sizes.sliderHandleWidth,
    animationSpec = if (reduced) snap() else GlorianaTheme.motion.spatial.fast.spec(),
    label = "slider-handle-width",
  )
  val handleWidthPx = with(density) { handleWidth.toPx() }
  val boxHeight = if (dense) sizes.sliderHandleDense else ElizabethTokens.targetTouch
  Box(
    modifier
      .fillMaxWidth()
      .height(boxHeight)
      .onSizeChanged { trackWidthPx = it.width.toFloat() }
      .onKeyEvent { event -> enabled && event.moved(scale, currentState, onChange) }
      .focusable(enabled, interactionSource)
      .sliderPointerInput(
        enabled = enabled,
        scale = scale,
        geometry = { currentGeometry },
        onChange = onChange,
        onPressedChange = { pressed = it },
        onDraggingChange = { dragging = it },
      ),
  ) {
    Canvas(Modifier.fillMaxSize()) {
      drawTrack(
        geometry = geometry,
        handleWidthPx = handleWidthPx,
        state = state,
        fraction = displayFraction,
        colors = TrackColors.of(colors, states, enabled),
        focused = focused,
      )
    }
    val bubbleX = if (trackWidthPx > 0f) geometry.centreOf(displayFraction) else 0f
    ValueIndicatorBubble(pressed && enabled && state.value != null, valueText, bubbleX)
  }
}

@Composable
private fun rememberSliderFraction(
  state: SliderState,
  scale: SliderScale,
  dragging: Boolean,
  reduced: Boolean,
): Float {
  val targetFraction = state.value?.let { scale.fraction(it) } ?: 0f
  val displayFraction = remember { Animatable(targetFraction) }
  var wasUnset by remember { mutableStateOf(state.value == null) }
  val motion = GlorianaTheme.motion
  LaunchedEffect(targetFraction, state.value == null) {
    when {
      state.value == null -> wasUnset = true
      dragging || reduced || wasUnset -> {
        wasUnset = false
        displayFraction.snapTo(targetFraction)
      }
      else -> displayFraction.animateTo(targetFraction, motion.spatial.fast.spec())
    }
  }
  return displayFraction.value
}

private sealed interface SliderGesture {
  fun advance(
    change: PointerInputChange?,
    touchSlop: Float,
    onDraggingStart: () -> Unit,
    onSelectX: (Float) -> Unit,
  ): SliderGesture

  data class Pending(val down: Offset) : SliderGesture {
    override fun advance(
      change: PointerInputChange?,
      touchSlop: Float,
      onDraggingStart: () -> Unit,
      onSelectX: (Float) -> Unit,
    ): SliderGesture = when {
      change == null || change.isConsumed -> Done
      !change.pressed -> {
        onSelectX(down.x)
        change.consume()
        Done
      }
      else -> decideDirection(change, touchSlop, onDraggingStart, onSelectX)
    }

    private fun decideDirection(
      change: PointerInputChange,
      touchSlop: Float,
      onDraggingStart: () -> Unit,
      onSelectX: (Float) -> Unit,
    ): SliderGesture {
      val dx = abs(change.position.x - down.x)
      val dy = abs(change.position.y - down.y)
      return when {
        dy > touchSlop && dy > dx -> Done
        dx > touchSlop && dx >= dy -> {
          onDraggingStart()
          onSelectX(change.position.x)
          change.consume()
          Dragging
        }
        else -> this
      }
    }
  }

  data object Dragging : SliderGesture {
    override fun advance(
      change: PointerInputChange?,
      touchSlop: Float,
      onDraggingStart: () -> Unit,
      onSelectX: (Float) -> Unit,
    ): SliderGesture {
      if (change == null || change.isConsumed || !change.pressed) return Done
      if (change.positionChange().x != 0f) onSelectX(change.position.x)
      change.consume()
      return Dragging
    }
  }

  data object Done : SliderGesture {
    override fun advance(
      change: PointerInputChange?,
      touchSlop: Float,
      onDraggingStart: () -> Unit,
      onSelectX: (Float) -> Unit,
    ): SliderGesture = Done
  }
}

private fun Modifier.sliderPointerInput(
  enabled: Boolean,
  scale: SliderScale,
  geometry: () -> TrackGeometry,
  onChange: (Double?) -> Unit,
  onPressedChange: (Boolean) -> Unit,
  onDraggingChange: (Boolean) -> Unit,
): Modifier = pointerInput(enabled, scale) {
  if (!enabled) return@pointerInput
  val touchSlop = viewConfiguration.touchSlop
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = true)
    onPressedChange(true)
    try {
      var gesture: SliderGesture = SliderGesture.Pending(down.position)
      while (gesture != SliderGesture.Done) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
        gesture = gesture.advance(
          change = change,
          touchSlop = touchSlop,
          onDraggingStart = { onDraggingChange(true) },
          onSelectX = { x -> onChange(geometry().valueAt(x, scale)) },
        )
      }
    } finally {
      onPressedChange(false)
      onDraggingChange(false)
    }
  }
}

@Composable
private fun ValueIndicatorBubble(visible: Boolean, text: String, handleCenterX: Float) {
  var shownText by remember { mutableStateOf(text) }
  SideEffect { if (visible) shownText = text }
  val reduced = GlorianaTheme.reducedMotion
  val motion = GlorianaTheme.motion
  val transition = updateTransition(visible, label = "slider-bubble")
  val scale by transition.animateFloat(
    transitionSpec = { if (reduced) snap() else motion.spatial.fast.spec() },
    label = "bubble-scale",
  ) { if (it) 1f else BUBBLE_REST_SCALE }
  val alpha by transition.animateFloat(
    transitionSpec = { if (reduced) snap() else motion.fade { fast } },
    label = "bubble-alpha",
  ) { if (it) 1f else 0f }
  if (!transition.currentState && !transition.targetState) return
  val gapPx = with(LocalDensity.current) { ElizabethTokens.space4.roundToPx() }
  val provider = remember(handleCenterX, gapPx) {
    object : PopupPositionProvider {
      override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
      ): IntOffset = IntOffset(
        x = (anchorBounds.left + handleCenterX.roundToInt() - popupContentSize.width / 2)
          .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
        y = (anchorBounds.top - popupContentSize.height - gapPx).coerceAtLeast(0),
      )
    }
  }
  Popup(popupPositionProvider = provider, properties = PopupProperties(focusable = false)) {
    Box(
      Modifier
        .testTag(SLIDER_VALUE_INDICATOR_TAG)
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
          this.alpha = alpha
        }
        .background(GlorianaTheme.colors.inverse, GlorianaTheme.shapes.pill)
        .padding(horizontal = ElizabethTokens.space10, vertical = ElizabethTokens.space4),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        shownText,
        style = GlorianaTheme.type.material.labelLarge.withTabularFigures(),
        color = GlorianaTheme.colors.inverseFg,
        maxLines = 1,
      )
    }
  }
}

private fun KeyEvent.moved(scale: SliderScale, state: SliderState, onChange: (Double?) -> Unit): Boolean {
  if (type != KeyEventType.KeyDown) return false
  val move = key.sliderMove
  return when {
    key == Key.Delete || key == Key.Backspace -> {
      onChange(null)
      true
    }
    move != null -> {
      onChange(scale.moved(state.value, move))
      true
    }
    else -> false
  }
}

private val Key.sliderMove: SliderMove?
  get() = when (this) {
    Key.DirectionRight -> SliderMove.StepUp
    Key.DirectionLeft -> SliderMove.StepDown
    Key.PageUp -> SliderMove.PageUp
    Key.PageDown -> SliderMove.PageDown
    Key.MoveHome -> SliderMove.ToStart
    Key.MoveEnd -> SliderMove.ToTop
    else -> null
  }

private class TrackGeometry(
  density: Density,
  val width: Float,
  sizes: LookSizes,
  dense: Boolean,
) {
  val grooveHeight = with(density) { (if (dense) sizes.sliderGrooveDense else sizes.sliderGrooveTouch).toPx() }
  val handleHeight = with(density) { (if (dense) sizes.sliderHandleDense else sizes.sliderHandleTouch).toPx() }
  val handleGap = with(density) { sizes.sliderHandleGap.toPx() }
  val stopRadius = with(density) { (sizes.sliderStop / 2).toPx() }
  val innerCorner = with(density) { ElizabethTokens.space2.toPx() }
  val focusWidth = with(density) { ElizabethTokens.focusWidth.toPx() }
  val focusOffset = with(density) { ElizabethTokens.focusOffset.toPx() }
  private val edgeInset = with(density) {
    (sizes.sliderHandleWidth / 2 + ElizabethTokens.focusOffset + ElizabethTokens.focusWidth).toPx()
  }
  private val lowestCentre = edgeInset
  private val highestCentre = (width - edgeInset).coerceAtLeast(edgeInset)

  fun centreOf(fraction: Float): Float = lowestCentre + fraction * (highestCentre - lowestCentre)

  fun valueAt(x: Float, scale: SliderScale): Double =
    scale.atFraction((x - lowestCentre) / (highestCentre - lowestCentre).coerceAtLeast(1f))
}

private class TrackColors(
  val inactive: Color,
  val active: Color,
  val muted: Color,
  val focus: Color,
) {
  companion object {
    fun of(colors: LookColors, states: LookStates, enabled: Boolean) = if (enabled) {
      TrackColors(
        inactive = colors.accentContainer,
        active = colors.accent,
        muted = colors.textSubtle,
        focus = colors.accent,
      )
    } else {
      val disabledActive = colors.text.copy(alpha = states.disabledAlpha)
      TrackColors(
        inactive = colors.text.copy(alpha = states.disabledContainerAlpha),
        active = disabledActive,
        muted = disabledActive,
        focus = colors.accent,
      )
    }
  }
}

private fun DrawScope.drawTrack(
  geometry: TrackGeometry,
  handleWidthPx: Float,
  state: SliderState,
  fraction: Float,
  colors: TrackColors,
  focused: Boolean,
) {
  val middle = size.height / 2
  val grooveTop = middle - geometry.grooveHeight / 2
  val pill = CornerRadius(geometry.grooveHeight / 2)
  val inner = CornerRadius(geometry.innerCorner)
  if (state.value == null) {
    drawRoundRect(
      colors.inactive,
      topLeft = Offset(0f, grooveTop),
      size = Size(geometry.width, geometry.grooveHeight),
      cornerRadius = pill,
    )
    if (focused) {
      val pad = geometry.focusOffset + geometry.focusWidth / 2
      val ringHeight = geometry.grooveHeight + pad * 2
      drawRoundRect(
        colors.focus,
        topLeft = Offset(geometry.focusWidth / 2, middle - ringHeight / 2),
        size = Size(geometry.width - geometry.focusWidth, ringHeight),
        cornerRadius = CornerRadius(ringHeight / 2),
        style = Stroke(geometry.focusWidth),
      )
    }
    return
  }
  val handleX = geometry.centreOf(fraction)
  val handleHalf = handleWidthPx / 2
  val activeEnd = (handleX - handleHalf - geometry.handleGap).coerceAtLeast(0f)
  if (state is SliderState.Set && activeEnd > 0f) {
    drawSegment(0f, activeEnd, grooveTop, geometry.grooveHeight, pill, inner, colors.active)
  }
  val inactiveStart = (handleX + handleHalf + geometry.handleGap).coerceAtMost(geometry.width)
  if (inactiveStart < geometry.width) {
    drawSegment(inactiveStart, geometry.width, grooveTop, geometry.grooveHeight, inner, pill, colors.inactive)
    val stopX = geometry.width - geometry.grooveHeight / 2
    if (stopX - geometry.stopRadius >= inactiveStart) {
      drawCircle(colors.active, geometry.stopRadius, Offset(stopX, middle))
    }
  }
  val handleTop = middle - geometry.handleHeight / 2
  drawRoundRect(
    if (state is SliderState.Set) colors.active else colors.muted,
    topLeft = Offset(handleX - handleHalf, handleTop),
    size = Size(handleWidthPx, geometry.handleHeight),
    cornerRadius = CornerRadius(handleHalf),
  )
  if (focused) {
    val pad = geometry.focusOffset + geometry.focusWidth / 2
    val ringWidth = handleWidthPx + pad * 2
    val ringHeight = geometry.handleHeight + pad * 2
    drawRoundRect(
      colors.focus,
      topLeft = Offset(handleX - ringWidth / 2, middle - ringHeight / 2),
      size = Size(ringWidth, ringHeight),
      cornerRadius = CornerRadius(ringWidth / 2),
      style = Stroke(geometry.focusWidth),
    )
  }
}

private fun DrawScope.drawSegment(
  left: Float,
  right: Float,
  top: Float,
  height: Float,
  startCorner: CornerRadius,
  endCorner: CornerRadius,
  color: Color,
) {
  val path = Path().apply {
    addRoundRect(
      RoundRect(
        left = left,
        top = top,
        right = right,
        bottom = top + height,
        topLeftCornerRadius = startCorner,
        bottomLeftCornerRadius = startCorner,
        topRightCornerRadius = endCorner,
        bottomRightCornerRadius = endCorner,
      ),
    )
  }
  drawPath(path, color)
}
