package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.ic_error_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.animateControlAlpha
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabled
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val NoteIcon = ElizabethTokens.iconInline
private val SuffixGap = ElizabethTokens.space8
private const val MULTI_LINE_LEAST = 3
private const val MULTI_LINE_MOST = 10
private const val SELECTION_ALPHA = 0.4f

@Composable
fun GlorianaTextField(
  value: String,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  readOnly: Boolean = false,
  placeholder: String? = null,
  error: String? = null,
  singleLine: Boolean = true,
  minLines: Int = if (singleLine) 1 else MULTI_LINE_LEAST,
  maxLines: Int = if (singleLine) 1 else MULTI_LINE_MOST,
  textStyle: TextStyle = GlorianaTheme.type.material.bodyLarge,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  suffix: String? = null,
  trailing: (@Composable () -> Unit)? = null,
  selectAll: Boolean = false,
  label: String? = null,
) {
  GlorianaTextField(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    enabled = enabled,
    readOnly = readOnly,
    placeholderSlot = placeholder?.let { text -> { FieldPlaceholder(text) } },
    error = error,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    textStyle = textStyle,
    visualTransformation = visualTransformation,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    suffix = suffix,
    trailing = trailing,
    selectAll = selectAll,
    label = label,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlorianaTextField(
  value: String,
  onValueChange: (String) -> Unit,
  placeholderSlot: (@Composable () -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  readOnly: Boolean = false,
  error: String? = null,
  singleLine: Boolean = true,
  minLines: Int = if (singleLine) 1 else MULTI_LINE_LEAST,
  maxLines: Int = if (singleLine) 1 else MULTI_LINE_MOST,
  textStyle: TextStyle = GlorianaTheme.type.material.bodyLarge,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  suffix: String? = null,
  trailing: (@Composable () -> Unit)? = null,
  selectAll: Boolean = false,
  label: String? = null,
) {
  var edited by remember {
    mutableStateOf(TextFieldValue(value, if (selectAll) TextRange(0, value.length) else TextRange(value.length)))
  }
  val shown = if (edited.text == value) edited else TextFieldValue(value, TextRange(value.length))
  LaunchedEffect(selectAll) { if (selectAll) edited = TextFieldValue(value, TextRange(0, value.length)) }
  GlorianaTextField(
    value = shown,
    onValueChange = { changed ->
      edited = changed
      if (changed.text != value) onValueChange(changed.text)
    },
    modifier = modifier,
    enabled = enabled,
    readOnly = readOnly,
    placeholderSlot = placeholderSlot,
    error = error,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    textStyle = textStyle,
    visualTransformation = visualTransformation,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    suffix = suffix,
    trailing = trailing,
    label = label,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlorianaTextField(
  value: TextFieldValue,
  onValueChange: (TextFieldValue) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  readOnly: Boolean = false,
  placeholderSlot: (@Composable () -> Unit)? = null,
  error: String? = null,
  singleLine: Boolean = true,
  minLines: Int = if (singleLine) 1 else MULTI_LINE_LEAST,
  maxLines: Int = if (singleLine) 1 else MULTI_LINE_MOST,
  textStyle: TextStyle = GlorianaTheme.type.material.bodyLarge,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  suffix: String? = null,
  trailing: (@Composable () -> Unit)? = null,
  placement: TextPlacement? = null,
  label: String? = null,
) {
  val colors = GlorianaTheme.colors
  val interactionSource = remember { MutableInteractionSource() }
  val focused by interactionSource.collectIsFocusedAsState()
  val hovered by interactionSource.collectIsHoveredAsState()
  val keyboard = rememberFieldKeyboardBinding(
    focused,
    singleLine,
    enabled && !readOnly,
    keyboardOptions,
    keyboardActions,
  )
  val effectiveLabel = claimHostedFieldLabel(label)
  val labelled = effectiveLabel != null
  val isError = error != null
  val lookState = FieldLookState(enabled = enabled, focused = focused, hovered = hovered, isError = isError)
  val density = FieldMetrics.of(GlorianaTheme.widthClass)
  val buttonSize = density.buttonSize(labelled)
  val valueColor = if (isError) colors.onDangerContainer else colors.text
  val suffixSlot: (@Composable () -> Unit)? =
    suffix?.let { text -> { Text(text, Modifier.padding(start = SuffixGap), style = textStyle) } }
  val trailingSlot: (@Composable () -> Unit)? =
    trailing?.let { slot -> { Box(Modifier.drawnAt(buttonSize), contentAlignment = Alignment.Center) { slot() } } }
  val selection = TextSelectionColors(colors.accent, colors.accent.copy(alpha = SELECTION_ALPHA))
  CompositionLocalProvider(LocalTextSelectionColors provides selection) {
    BasicTextField(
      value = value,
      onValueChange = onValueChange,
      modifier = modifier
        .hoverable(interactionSource, enabled)
        .then(keyboard.modifier)
        .defaultMinSize(minHeight = density.minHeight(labelled))
        .semantics { if (error != null) error(error) },
      enabled = enabled,
      readOnly = readOnly,
      textStyle = textStyle.copy(color = valueColor.disabledUnless(enabled)),
      cursorBrush = SolidColor(if (isError) colors.danger else colors.accent),
      visualTransformation = visualTransformation,
      keyboardOptions = keyboard.options,
      keyboardActions = keyboard.actions,
      interactionSource = interactionSource,
      singleLine = singleLine,
      minLines = minLines,
      maxLines = maxLines,
      onTextLayout = { placement?.layout = it },
    ) { innerTextField ->
      FieldDecoration(
        value = value.text, innerTextField = innerTextField, placement = placement, lookState = lookState,
        singleLine = singleLine, visualTransformation = visualTransformation, interactionSource = interactionSource,
        label = effectiveLabel, placeholderSlot = placeholderSlot, textStyle = textStyle,
        suffixSlot = suffixSlot, trailingSlot = trailingSlot, colors = glorianaFieldColors(),
        contentPadding = fieldContentPadding(labelled, singleLine, endsInButton = trailing != null),
      )
    }
  }
}

internal data class FieldLookState(
  val enabled: Boolean,
  val focused: Boolean,
  val hovered: Boolean,
  val isError: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldDecoration(
  value: String,
  innerTextField: @Composable () -> Unit,
  placement: TextPlacement?,
  lookState: FieldLookState,
  singleLine: Boolean,
  visualTransformation: VisualTransformation,
  interactionSource: MutableInteractionSource,
  label: String?,
  placeholderSlot: (@Composable () -> Unit)?,
  textStyle: TextStyle,
  suffixSlot: (@Composable () -> Unit)?,
  trailingSlot: (@Composable () -> Unit)?,
  colors: TextFieldColors,
  contentPadding: PaddingValues,
) {
  TextFieldDefaults.DecorationBox(
    value = value,
    innerTextField = placement?.let { { Box(it.modifier) { innerTextField() } } } ?: innerTextField,
    enabled = lookState.enabled,
    singleLine = singleLine,
    visualTransformation = visualTransformation,
    interactionSource = interactionSource,
    isError = lookState.isError,
    label = label?.let { text -> { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    placeholder = placeholderSlot?.let { slot -> { ProvideTextStyle(textStyle, slot) } },
    trailingIcon = trailingSlot,
    suffix = suffixSlot,
    shape = GlorianaTheme.shapes.control,
    colors = colors,
    contentPadding = contentPadding,
    container = { Box(Modifier.fieldSurface(lookState, GlorianaTheme.shapes.control)) },
  )
}

@Composable
internal fun Modifier.fieldSurface(state: FieldLookState, shape: Shape): Modifier {
  val colors = GlorianaTheme.colors
  val fill by animateLookColor(
    when {
      !state.enabled -> colors.surface2
      state.isError -> colors.dangerContainer
      state.focused -> colors.raised
      else -> colors.surface3
    },
    label = "field-fill",
  )
  val hoverAlpha by animateControlAlpha(
    if (state.enabled && state.hovered && !state.focused) GlorianaTheme.states.stateLayerHover else 0f,
    label = "field-hover",
  )
  val edge = if (state.enabled && state.focused) {
    Modifier.border(ElizabethTokens.focusWidth, if (state.isError) colors.danger else colors.accent, shape)
  } else {
    Modifier
  }
  return background(fill, shape)
    .then(if (hoverAlpha > 0f) Modifier.background(colors.text.copy(alpha = hoverAlpha), shape) else Modifier)
    .then(edge)
}

internal enum class FieldDensity(val minHeight: Dp, private val dense: Boolean) {
  Touch(ElizabethTokens.targetTouch, dense = false),
  Dense(ElizabethTokens.targetDense, dense = true),
  ;

  fun minHeight(labelled: Boolean): Dp = if (dense && !labelled) minHeight else ElizabethTokens.targetTouch

  fun buttonSize(labelled: Boolean): Dp = when {
    !dense -> ElizabethTokens.targetTouch - ElizabethTokens.space8
    labelled -> ElizabethTokens.targetTouch - ElizabethTokens.space12
    else -> ElizabethTokens.targetDense - ElizabethTokens.space4
  }
}

internal object FieldMetrics {
  fun of(widthClass: WidthClass): FieldDensity = if (widthClass.pointerDense) FieldDensity.Dense else FieldDensity.Touch
}

private fun fieldContentPadding(labelled: Boolean, singleLine: Boolean, endsInButton: Boolean): PaddingValues {
  val horizontal = if (labelled) ElizabethTokens.space16 else ElizabethTokens.space12
  val vertical = when {
    labelled -> ElizabethTokens.space8
    singleLine -> 0.dp
    else -> ElizabethTokens.space10
  }
  val end = if (endsInButton) ElizabethTokens.space2 else horizontal
  return PaddingValues(start = horizontal, end = end, top = vertical, bottom = vertical)
}

@Composable
internal fun FieldPlaceholder(text: String, modifier: Modifier = Modifier) {
  Text(text, modifier, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

internal fun Modifier.drawnAt(size: Dp): Modifier = layout { measurable, _ ->
  val placeable = measurable.measure(Constraints())
  val side = size.roundToPx()
  layout(side, side) { placeable.place((side - placeable.width) / 2, (side - placeable.height) / 2) }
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
    disabledLabelColor = colors.textSubtle.disabled(),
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

@Composable
fun LabelledField(
  label: String,
  modifier: Modifier = Modifier,
  hint: AnnotatedString? = null,
  error: String? = null,
  optional: Boolean = false,
  enabled: Boolean = true,
  field: @Composable () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val shownLabel = if (optional) stringResource(Res.string.field_optional, label) else label
  val end = remember { LabelEnd() }
  end.hostedLabel = shownLabel
  LabelledFieldLayout(
    gap = spacing.s6,
    field = { HostingLabelEnd(end, field) },
    header = {
      if (!end.labelClaimed || end.content != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          if (!end.labelClaimed) {
            Text(
              shownLabel,
              Modifier.weight(1f),
              style = type.labelMedium,
              color = (if (error != null) colors.dangerText else colors.textSubtle).disabledUnless(enabled),
            )
          } else {
            Spacer(Modifier.weight(1f))
          }
          end.Shown()
        }
      }
    },
    note = { FieldNote(hint, error, enabled = enabled) },
    modifier = modifier,
  )
}

internal val FieldHintGap = ElizabethTokens.space4

@Composable
fun FieldNote(
  hint: AnnotatedString?,
  error: String?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val reduced = GlorianaTheme.reducedMotion
  val motion = GlorianaTheme.motion
  Box(modifier.animateContentSize(if (reduced) snap() else motion.spatial.fast.spec())) {
    AnimatedContent(
      targetState = error to hint,
      transitionSpec = {
        val fade = if (reduced) snap() else motion.fade { fast }
        fadeIn(fade) togetherWith fadeOut(fade)
      },
      label = "field-note",
    ) { (shownError, shownHint) ->
      when {
        shownError != null -> Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
        ) {
          Icon(
            painterResource(Res.drawable.ic_error_20),
            null,
            Modifier.size(NoteIcon),
            tint = colors.dangerText.disabledUnless(enabled),
          )
          Text(shownError, style = type.bodySmall, color = colors.dangerText.disabledUnless(enabled))
        }
        shownHint != null -> Text(shownHint, style = type.bodySmall, color = colors.textSubtle.disabledUnless(enabled))
      }
    }
  }
}
