package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.disabled

private val ErrorOutline = 2.dp
private val RestOutline = 1.dp
private val SuffixGap = 8.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun fieldFrame(
  state: TextFieldState,
  mask: OutputTransformation?,
  enabled: Boolean,
  isError: Boolean,
  lineLimits: TextFieldLineLimits,
  interactionSource: MutableInteractionSource,
  textStyle: TextStyle,
  placeholder: (@Composable () -> Unit)?,
  suffix: String?,
  trailing: (@Composable () -> Unit)?,
): TextFieldDecorator {
  val metrics = FieldMetrics.of(GlorianaTheme.widthClass)
  val colors = glorianaFieldColors()
  val end: (@Composable () -> Unit)? = if (suffix == null && trailing == null) {
    null
  } else {
    { FieldEnd(suffix, textStyle, trailing, metrics) }
  }
  return OutlinedTextFieldDefaults.decorator(
    state = state,
    enabled = enabled,
    lineLimits = lineLimits,
    outputTransformation = mask,
    interactionSource = interactionSource,
    isError = isError,
    placeholder = placeholder?.let { slot -> { ProvideTextStyle(textStyle, slot) } },
    suffix = end,
    colors = colors,
    contentPadding = metrics.padding(
      singleLine = lineLimits == TextFieldLineLimits.SingleLine,
      endsInButton = trailing != null,
    ),
    container = { FieldContainer(enabled, isError, interactionSource, colors) },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldContainer(
  enabled: Boolean,
  isError: Boolean,
  interactionSource: MutableInteractionSource,
  colors: TextFieldColors,
) {
  OutlinedTextFieldDefaults.Container(
    enabled = enabled,
    isError = isError,
    interactionSource = interactionSource,
    colors = colors,
    shape = GlorianaTheme.shapes.control,
    focusedBorderThickness = ErrorOutline,
    unfocusedBorderThickness = if (isError) ErrorOutline else RestOutline,
  )
}

internal class FieldMetrics private constructor(val minHeight: Dp, val buttonSize: Dp) {
  fun padding(singleLine: Boolean, endsInButton: Boolean): PaddingValues {
    val vertical = if (singleLine) 0.dp else MultiLineVertical
    val end = if (endsInButton) ButtonInset else Horizontal
    return PaddingValues(start = Horizontal, end = end, top = vertical, bottom = vertical)
  }

  companion object {
    private val Horizontal = 12.dp
    private val MultiLineVertical = 10.dp
    private val ButtonInset = 2.dp
    private val Pointer = FieldMetrics(minHeight = 36.dp, buttonSize = 32.dp)
    private val Touch = FieldMetrics(minHeight = 40.dp, buttonSize = 36.dp)

    fun of(widthClass: WidthClass): FieldMetrics = if (widthClass.pointerDense) Pointer else Touch
  }
}

@Composable
private fun FieldEnd(
  suffix: String?,
  textStyle: TextStyle,
  trailing: (@Composable () -> Unit)?,
  metrics: FieldMetrics,
) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    if (suffix != null) Text(suffix, Modifier.padding(start = SuffixGap), style = textStyle)
    if (trailing != null) Box(Modifier.drawnAt(metrics.buttonSize), contentAlignment = Alignment.Center) { trailing() }
  }
}

internal fun Modifier.drawnAt(size: Dp): Modifier = layout { measurable, _ ->
  val placeable = measurable.measure(Constraints())
  val side = size.roundToPx()
  layout(side, side) { placeable.place((side - placeable.width) / 2, (side - placeable.height) / 2) }
}

@Composable
private fun glorianaFieldColors(): TextFieldColors {
  val colors = GlorianaTheme.colors
  return OutlinedTextFieldDefaults.colors(
    focusedTextColor = colors.text,
    unfocusedTextColor = colors.text,
    disabledTextColor = colors.text.disabled(),
    errorTextColor = colors.text,
    focusedContainerColor = colors.raised,
    unfocusedContainerColor = colors.raised,
    disabledContainerColor = colors.raised,
    errorContainerColor = colors.raised,
    cursorColor = colors.accent,
    errorCursorColor = colors.dangerText,
    focusedBorderColor = colors.accent,
    unfocusedBorderColor = colors.borderStrong,
    disabledBorderColor = colors.borderStrong.disabled(),
    errorBorderColor = colors.dangerText,
    focusedPlaceholderColor = colors.textSubtle,
    unfocusedPlaceholderColor = colors.textSubtle,
    errorPlaceholderColor = colors.textSubtle,
    focusedSuffixColor = colors.textSubtle,
    unfocusedSuffixColor = colors.textSubtle,
    errorSuffixColor = colors.textSubtle,
    disabledSuffixColor = colors.textSubtle.disabled(),
  )
}
