package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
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
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.slider_name_and_range
import dev.marzahn.gloriana.ui.resources.slider_not_sent
import dev.marzahn.gloriana.ui.resources.slider_out_of_range
import dev.marzahn.gloriana.ui.resources.slider_unset
import dev.marzahn.gloriana.ui.resources.slider_unset_action
import dev.marzahn.gloriana.ui.resources.slider_unset_value
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.stringResource

private val UnsetButtonSize = ElizabethTokens.targetDense
private val UnsetBoxGap = ElizabethTokens.space4
private val HeaderGap = ElizabethTokens.space12

internal const val SLIDER_TRACK_TAG = "slider-track"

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
  amount: SliderAmount,
  scale: SliderScale,
  rangeText: String,
  shown: @Composable (Double) -> String,
  onType: (String) -> Unit,
  onChange: (Double?) -> Unit,
  modifier: Modifier = Modifier,
  amountModifier: Modifier = Modifier,
  error: String? = null,
  enabled: Boolean = true,
) {
  val state = amount.state(scale)
  val edits = SliderEdits(amount, scale, remember { mutableStateOf(null) }, onType, onChange)
  val shownError = error.takeUnless { edits.isTyping }
  val nameAndRange = stringResource(Res.string.slider_name_and_range, name, rangeText)
  val notSent = stringResource(Res.string.slider_not_sent)
  val unsetAction = stringResource(Res.string.slider_unset_action)
  val boxText = state.value?.let { shown(it) } ?: stringResource(Res.string.slider_unset_value)
  val spoken = when (state) {
    is SliderState.NotSent -> notSent
    is SliderState.OutOfRange -> stringResource(Res.string.slider_out_of_range, boxText)
    is SliderState.Set -> boxText
  }
  val trackFocus = remember { FocusRequester() }
  Column(
    modifier.semantics(mergeDescendants = true) {
      contentDescription = nameAndRange
      stateDescription = spoken
      progressBarRangeInfo = ProgressBarRangeInfo(
        current = (state.value?.coerceIn(scale.range) ?: scale.range.start).toFloat(),
        range = scale.range.start.toFloat()..scale.range.endInclusive.toFloat(),
        steps = scale.stepsBetweenEnds,
      )
      if (shownError != null) error(shownError)
      if (enabled) {
        setProgress { target ->
          edits.move(scale.snapped(target.toDouble()))
          true
        }
        if (amount.canClear) {
          customActions = listOf(
            CustomAccessibilityAction(unsetAction) {
              edits.move(null)
              true
            },
          )
        }
      } else {
        disabled()
      }
    },
    verticalArrangement = Arrangement.spacedBy(ElizabethTokens.space4),
  ) {
    SliderHeader(
      name = name,
      hint = hint,
      error = shownError,
      amount = amount,
      enabled = enabled,
      onUnset = {
        edits.move(null)
        trackFocus.requestFocus()
      },
    ) { SliderAmountField(name, amount, scale, shownError, enabled, edits, amountModifier) }
    SliderTrack(state, scale, boxText, enabled, edits::move, Modifier.focusRequester(trackFocus))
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
  amount: SliderAmount,
  enabled: Boolean,
  onUnset: () -> Unit,
  amountField: @Composable () -> Unit,
) {
  Row(Modifier.keptInViewWhileTypedIn(), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(
          name,
          style = GlorianaTheme.type.material.labelMedium,
          color = GlorianaTheme.colors.text.disabledUnless(enabled),
        )
        FieldNote(hint?.let(::AnnotatedString), error, enabled = enabled)
      }
      if (amount.canUnset) {
        UnsetSlot(name, amount.canClear, enabled, onUnset)
      } else {
        Spacer(Modifier.width(HeaderGap))
      }
    }
    amountField()
  }
}

@Composable
private fun UnsetSlot(name: String, canClear: Boolean, enabled: Boolean, onUnset: () -> Unit) {
  val widthClass = GlorianaTheme.widthClass
  Box(
    Modifier
      .padding(
        start = widthClass.gapPast(UnsetButtonSize, HeaderGap),
        end = widthClass.gapPast(UnsetButtonSize, UnsetBoxGap),
      )
      .size(widthClass.targetBox(UnsetButtonSize)),
    contentAlignment = Alignment.Center,
  ) {
    if (canClear) {
      val unsetLabel = stringResource(Res.string.slider_unset, name)
      GlorianaTooltip(unsetLabel) {
        GlorianaIconButton(Res.drawable.ic_close, unsetLabel, onUnset, enabled = enabled, size = UnsetButtonSize)
      }
    }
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
  val keyboardFocused = focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard
  val sizes = GlorianaTheme.sizes
  val dense = GlorianaTheme.widthClass.pointerDense
  val currentState by rememberUpdatedState(state)
  val density = LocalDensity.current
  val press = remember { SliderPress() }
  var trackWidth by remember { mutableFloatStateOf(0f) }
  val geometry = remember(density, trackWidth, sizes, dense) { TrackGeometry(density, trackWidth, sizes, dense) }
  val fraction = rememberSliderFraction(state, scale, press.dragging)
  val pressed = press.pressed && enabled
  val handleWidth by animateDpAsState(
    targetValue = if (pressed) sizes.sliderHandlePressedWidth else sizes.sliderHandleWidth,
    animationSpec = if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.spatial.fast.spec(),
    label = "slider-handle-width",
  )
  val trackColors = TrackColors.of(GlorianaTheme.colors, GlorianaTheme.states, enabled)
  Box(
    modifier
      .testTag(SLIDER_TRACK_TAG)
      .fillMaxWidth()
      .height(if (dense) sizes.sliderHandleDense else ElizabethTokens.targetTouch)
      .onSizeChanged { trackWidth = it.width.toFloat() }
      .onKeyEvent { event -> enabled && event.moved(scale, currentState, onChange) }
      .focusable(enabled, interactionSource)
      .sliderPress(press, enabled) { x -> onChange(geometry.valueAt(x, scale)) },
  ) {
    Canvas(Modifier.fillMaxSize()) {
      if (state is SliderState.NotSent) {
        drawUnsetTrack(geometry, trackColors, keyboardFocused)
      } else {
        val handle = geometry.handle(fraction, handleWidth.toPx())
        drawTrack(geometry, handle, trackColors, keyboardFocused)
      }
    }
    SliderValueBubble(pressed && state.value != null, valueText, geometry.centreOf(fraction))
  }
}

@Composable
private fun rememberSliderFraction(state: SliderState, scale: SliderScale, dragging: Boolean): Float {
  val targetFraction = state.value?.let { scale.fraction(it) } ?: 0f
  val displayFraction = remember { Animatable(targetFraction) }
  var wasUnset by remember { mutableStateOf(state.value == null) }
  val motion = GlorianaTheme.motion
  val reduced = GlorianaTheme.reducedMotion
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
