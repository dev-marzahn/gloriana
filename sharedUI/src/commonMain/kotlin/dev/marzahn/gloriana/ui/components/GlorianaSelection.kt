package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Indication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateControlAlpha
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.focusRing

private const val HALF = 0.5f
private const val DASH_START_X = 0.25f
private const val DASH_END_X = 0.75f
private const val CHECK_START_X = 5f / 24f
private const val CHECK_START_Y = 12.5f / 24f
private const val CHECK_MID_X = 9.5f / 24f
private const val CHECK_MID_Y = 17f / 24f
private const val CHECK_END_X = 19f / 24f
private const val CHECK_END_Y = 7.5f / 24f

@Composable
fun SelectableRow(
  selected: Boolean,
  onSelect: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  content: @Composable (MutableInteractionSource) -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  Box(modifier.selectable(selected, source, null, enabled, Role.RadioButton, onSelect)) {
    content(source)
  }
}

@Composable
fun ToggleableRow(
  checked: Boolean,
  role: Role,
  onChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  indication: Indication? = null,
  content: @Composable (MutableInteractionSource) -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  Box(modifier.toggleable(checked, source, indication, enabled, role, onChange)) {
    content(source)
  }
}

@Composable
fun GlorianaCheckbox(
  checked: Boolean,
  onCheckedChange: ((Boolean) -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  invalid: Boolean = false,
  interactionSource: MutableInteractionSource? = null,
) {
  GlorianaCheckbox(
    state = if (checked) ToggleableState.On else ToggleableState.Off,
    onClick = onCheckedChange?.let { change -> { change(!checked) } },
    modifier = modifier,
    enabled = enabled,
    invalid = invalid,
    interactionSource = interactionSource,
  )
}

@Composable
fun GlorianaCheckbox(
  state: ToggleableState,
  onClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  invalid: Boolean = false,
  interactionSource: MutableInteractionSource? = null,
) {
  val source = interactionSource ?: remember { MutableInteractionSource() }
  val marked = state != ToggleableState.Off
  val palette = ChoiceKind.Checkbox.palette(GlorianaTheme.colors, GlorianaTheme.states, marked, enabled, invalid)
  val fillColor by animateLookColor(palette.fill, label = "checkbox-fill")
  val borderColor by animateLookColor(palette.border, label = "checkbox-border")
  val glyphColor by animateLookColor(palette.mark, label = "checkbox-glyph")
  val interactionModifier = if (onClick != null) {
    Modifier.triStateToggleable(
      state = state,
      interactionSource = source,
      indication = null,
      enabled = enabled,
      role = Role.Checkbox,
      onClick = onClick,
    )
  } else {
    Modifier
  }

  val shape = GlorianaTheme.shapes.tag
  ChoiceFrame(source, GlorianaTheme.sizes.choiceSize, shape, palette.halo, modifier.then(interactionModifier)) {
    Box(
      Modifier
        .fillMaxSize()
        .background(fillColor, shape)
        .border(ElizabethTokens.focusWidth, borderColor, shape),
    ) {
      CheckboxMark(state = state, marked = marked, glyphColor = glyphColor)
    }
  }
}

@Composable
private fun CheckboxMark(state: ToggleableState, marked: Boolean, glyphColor: Color) {
  val strokeWidth = GlorianaTheme.sizes.iconStroke
  val markScale = animateFloatAsState(if (marked) 1f else 0f, spatialFastSpec(), label = "checkbox-scale")
  val markAlpha = animateControlAlpha(if (marked) 1f else 0f, label = "checkbox-alpha")
  val transition = updateTransition(state, label = "checkbox-mark")
  val shownGlyph = if (marked) state else transition.segment.initialState

  Canvas(
    Modifier.fillMaxSize().padding(ElizabethTokens.focusWidth).graphicsLayer {
      scaleX = markScale.value
      scaleY = markScale.value
      alpha = markAlpha.value
    },
  ) {
    val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (shownGlyph == ToggleableState.Indeterminate) {
      drawLine(
        color = glyphColor,
        start = Offset(size.width * DASH_START_X, size.height * HALF),
        end = Offset(size.width * DASH_END_X, size.height * HALF),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round,
      )
    } else {
      val path = Path().apply {
        moveTo(size.width * CHECK_START_X, size.height * CHECK_START_Y)
        lineTo(size.width * CHECK_MID_X, size.height * CHECK_MID_Y)
        lineTo(size.width * CHECK_END_X, size.height * CHECK_END_Y)
      }
      drawPath(path, glyphColor, style = stroke)
    }
  }
}

@Composable
fun GlorianaRadioButton(
  selected: Boolean,
  onClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  interactionSource: MutableInteractionSource? = null,
) {
  val source = interactionSource ?: remember { MutableInteractionSource() }
  val pill = GlorianaTheme.shapes.pill
  val palette = ChoiceKind.Radio.palette(GlorianaTheme.colors, GlorianaTheme.states, selected, enabled)
  val ringColor by animateLookColor(palette.border, label = "radio-ring")
  val fillColor by animateLookColor(palette.fill, label = "radio-fill")
  val dotColor by animateLookColor(palette.mark, label = "radio-dot")
  val interactionModifier = if (onClick != null) {
    Modifier.selectable(
      selected = selected,
      interactionSource = source,
      indication = null,
      enabled = enabled,
      role = Role.RadioButton,
      onClick = onClick,
    )
  } else {
    Modifier
  }

  ChoiceFrame(
    source = source,
    markSize = GlorianaTheme.sizes.choiceRadio,
    markShape = pill,
    haloColor = palette.halo,
    modifier = modifier.then(interactionModifier),
  ) {
    RadioMark(selected = selected, fillColor = fillColor, ringColor = ringColor, dotColor = dotColor)
  }
}

@Composable
private fun RadioMark(selected: Boolean, fillColor: Color, ringColor: Color, dotColor: Color) {
  val pill = GlorianaTheme.shapes.pill
  val dotScale = animateFloatAsState(if (selected) 1f else 0f, spatialFastSpec(), label = "radio-scale")
  val dotAlpha = animateControlAlpha(if (selected) 1f else 0f, label = "radio-alpha")
  Box(
    Modifier
      .fillMaxSize()
      .background(fillColor, pill)
      .border(ElizabethTokens.focusWidth, ringColor, pill),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier
        .size(GlorianaTheme.sizes.choiceDot)
        .graphicsLayer {
          scaleX = dotScale.value
          scaleY = dotScale.value
          alpha = dotAlpha.value
        }
        .background(dotColor, pill),
    )
  }
}

@Composable
private fun ChoiceFrame(
  source: MutableInteractionSource,
  markSize: Dp,
  markShape: Shape,
  haloColor: Color,
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  Box(modifier.minimumInteractiveComponentSize(), contentAlignment = Alignment.Center) {
    ChoiceHalo(source, haloColor)
    Box(
      Modifier.size(markSize).focusRing(source, markShape),
      contentAlignment = Alignment.Center,
      content = content,
    )
  }
}
