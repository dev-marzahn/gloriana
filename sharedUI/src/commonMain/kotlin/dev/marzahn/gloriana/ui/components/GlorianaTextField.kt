package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.ic_error_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.disabled
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val ErrorOutline = 2.dp
private val RestOutline = 1.dp
private val NoteIcon = 16.dp
private val SuffixGap = 8.dp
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
) {
  val colors = GlorianaTheme.colors
  val interactionSource = remember { MutableInteractionSource() }
  val focused by interactionSource.collectIsFocusedAsState()
  val keyboard = rememberFieldKeyboardBinding(
    focused,
    singleLine,
    enabled && !readOnly,
    keyboardOptions,
    keyboardActions,
  )
  val fieldColors = glorianaFieldColors()
  val isError = error != null
  val selection = TextSelectionColors(colors.accent, colors.accent.copy(alpha = SELECTION_ALPHA))
  val metrics = FieldMetrics.of(GlorianaTheme.widthClass)
  CompositionLocalProvider(LocalTextSelectionColors provides selection) {
    BasicTextField(
      value = value,
      onValueChange = onValueChange,
      modifier = modifier
        .then(keyboard.modifier)
        .defaultMinSize(minHeight = metrics.minHeight)
        .semantics { if (error != null) error(error) },
      enabled = enabled,
      readOnly = readOnly,
      textStyle = textStyle.copy(color = colors.text.disabledUnless(enabled)),
      cursorBrush = SolidColor(if (isError) colors.dangerText else colors.accent),
      visualTransformation = visualTransformation,
      keyboardOptions = keyboard.options,
      keyboardActions = keyboard.actions,
      interactionSource = interactionSource,
      singleLine = singleLine,
      minLines = minLines,
      maxLines = maxLines,
      onTextLayout = { placement?.layout = it },
    ) { innerTextField ->
      val endSlot: (@Composable () -> Unit)? = if (suffix == null && trailing == null) {
        null
      } else {
        { FieldEnd(suffix, textStyle, trailing, metrics) }
      }
      OutlinedTextFieldDefaults.DecorationBox(
        value = value.text,
        innerTextField = placement?.let { { Box(it.modifier) { innerTextField() } } } ?: innerTextField,
        enabled = enabled,
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        interactionSource = interactionSource,
        isError = isError,
        placeholder = placeholderSlot?.let { slot -> { ProvideTextStyle(textStyle, slot) } },
        suffix = endSlot,
        colors = fieldColors,
        contentPadding = metrics.padding(singleLine, endsInButton = trailing != null),
        container = { FieldContainer(enabled, isError, interactionSource, fieldColors) },
      )
    }
  }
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
internal fun FieldPlaceholder(text: String, modifier: Modifier = Modifier) {
  Text(text, modifier, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

@Composable
fun LabelledField(
  label: String,
  modifier: Modifier = Modifier,
  hint: AnnotatedString? = null,
  error: String? = null,
  optional: Boolean = false,
  field: @Composable () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val end = remember { LabelEnd() }
  Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
    val shownLabel = if (optional) stringResource(Res.string.field_optional, label) else label
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(shownLabel, Modifier.weight(1f), style = type.labelMedium, color = colors.textSubtle)
      end.Shown()
    }
    HostingLabelEnd(end, field)
    FieldNote(hint, error)
  }
}

internal val FieldHintGap = 4.dp

@Composable
fun FieldNote(hint: AnnotatedString?, error: String?, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  when {
    error != null -> Row(
      modifier,
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      Icon(painterResource(Res.drawable.ic_error_20), null, Modifier.size(NoteIcon), tint = colors.dangerText)
      Text(error, style = type.bodySmall, color = colors.dangerText)
    }
    hint != null -> Text(hint, modifier, style = type.bodySmall, color = colors.textSubtle)
  }
}
