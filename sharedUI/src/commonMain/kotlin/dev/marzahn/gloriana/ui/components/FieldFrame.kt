package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.animateControlAlpha
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabled

private val SuffixGap = ElizabethTokens.space8

@Composable
@ReadOnlyComposable
internal fun Modifier.widthForTextSize(width: Dp): Modifier = width(width * LocalDensity.current.fontScale)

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
  label: String?,
  placeholder: (@Composable () -> Unit)?,
  suffix: String?,
  trailing: (@Composable () -> Unit)?,
): TextFieldDecorator {
  val metrics = FieldMetrics.of(GlorianaTheme.widthClass, labelled = label != null)
  val shape = GlorianaTheme.shapes.control
  return TextFieldDefaults.decorator(
    state = state,
    enabled = enabled,
    lineLimits = lineLimits,
    outputTransformation = mask,
    interactionSource = interactionSource,
    label = label?.let { text -> { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    isError = isError,
    placeholder = placeholder?.let { slot -> { ProvideTextStyle(textStyle, slot) } },
    trailingIcon = trailing?.let { slot ->
      { Box(Modifier.drawnAt(metrics.buttonSize), contentAlignment = Alignment.Center) { slot() } }
    },
    suffix = suffix?.let { text -> { Text(text, Modifier.padding(start = SuffixGap), style = textStyle) } },
    colors = glorianaFieldColors(),
    contentPadding = metrics.padding(
      singleLine = lineLimits == TextFieldLineLimits.SingleLine,
      endsInButton = trailing != null,
    ),
    container = { Box(Modifier.fieldSurface(interactionSource, shape, enabled, isError)) },
  )
}

@Composable
internal fun Modifier.fieldSurface(
  interactionSource: InteractionSource,
  shape: Shape,
  enabled: Boolean,
  isError: Boolean = false,
): Modifier {
  val focused by interactionSource.collectIsFocusedAsState()
  val hovered by interactionSource.collectIsHoveredAsState()
  val colors = GlorianaTheme.colors
  val fill by animateLookColor(
    when {
      !enabled -> colors.surface2
      isError -> colors.dangerContainer
      focused -> colors.raised
      else -> colors.surface3
    },
    label = "field-fill",
  )
  val hoverAlpha by animateControlAlpha(
    if (enabled && hovered && !focused) GlorianaTheme.states.stateLayerHover else 0f,
    label = "field-hover",
  )
  val surface = background(fill, shape).background(colors.text.copy(alpha = hoverAlpha), shape)
  if (!enabled || !focused) return surface
  return surface.border(ElizabethTokens.focusWidth, if (isError) colors.danger else colors.accent, shape)
}

internal class FieldMetrics private constructor(private val labelled: Boolean, dense: Boolean) {
  val minHeight: Dp = if (dense && !labelled) ElizabethTokens.targetDense else ElizabethTokens.targetTouch

  val buttonSize: Dp = minHeight - when {
    !dense -> ElizabethTokens.space8
    labelled -> ElizabethTokens.space12
    else -> ElizabethTokens.space4
  }

  fun padding(singleLine: Boolean, endsInButton: Boolean): PaddingValues {
    val horizontal = if (labelled) ElizabethTokens.space16 else ElizabethTokens.space12
    val vertical = when {
      labelled -> ElizabethTokens.space4
      singleLine -> 0.dp
      else -> ElizabethTokens.space12
    }
    val end = if (endsInButton) ElizabethTokens.space2 else horizontal
    return PaddingValues(start = horizontal, end = end, top = vertical, bottom = vertical)
  }

  companion object {
    fun of(widthClass: WidthClass, labelled: Boolean = false) = FieldMetrics(labelled, dense = widthClass.pointerDense)
  }
}

internal fun Modifier.drawnAt(size: Dp): Modifier = layout { measurable, _ ->
  val placeable = measurable.measure(Constraints())
  val side = size.roundToPx()
  layout(side, side) { placeable.place((side - placeable.width) / 2, (side - placeable.height) / 2) }
}

@Composable
@ReadOnlyComposable
internal fun fieldLabelColor(enabled: Boolean, isError: Boolean = false): Color {
  val colors = GlorianaTheme.colors
  return when {
    !enabled -> colors.text.disabled()
    isError -> colors.dangerText
    else -> colors.textSubtle
  }
}

@Composable
private fun glorianaFieldColors(): TextFieldColors {
  val colors = GlorianaTheme.colors
  return TextFieldDefaults.colors(
    focusedTextColor = colors.text,
    unfocusedTextColor = colors.text,
    disabledTextColor = colors.text.disabled(),
    errorTextColor = colors.onDangerContainer,
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    errorContainerColor = Color.Transparent,
    cursorColor = colors.accent,
    errorCursorColor = colors.danger,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
    focusedLabelColor = colors.accentText,
    unfocusedLabelColor = colors.textSubtle,
    disabledLabelColor = fieldLabelColor(enabled = false),
    errorLabelColor = colors.dangerText,
    focusedPlaceholderColor = colors.textSubtle,
    unfocusedPlaceholderColor = colors.textSubtle,
    disabledPlaceholderColor = colors.textSubtle.disabled(),
    errorPlaceholderColor = colors.textSubtle,
    focusedSuffixColor = colors.textSubtle,
    unfocusedSuffixColor = colors.textSubtle,
    errorSuffixColor = colors.onDangerContainer,
    disabledSuffixColor = colors.textSubtle.disabled(),
  )
}
