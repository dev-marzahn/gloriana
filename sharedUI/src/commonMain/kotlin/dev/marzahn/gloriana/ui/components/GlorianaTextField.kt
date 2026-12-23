package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldLineLimits.MultiLine
import androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.ic_error_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val NoteIcon = 16.dp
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
  hidden: Boolean = false,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  suffix: String? = null,
  trailing: (@Composable () -> Unit)? = null,
  selectAll: Boolean = false,
  answer: PageAnswer = PageAnswer.Later(),
) {
  GlorianaTextField(
    text = rememberFieldText(value, onValueChange, answer, selectAll),
    modifier = modifier,
    enabled = enabled,
    readOnly = readOnly,
    placeholderSlot = placeholder?.let { text -> { FieldPlaceholder(text) } },
    error = error,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    textStyle = textStyle,
    hidden = hidden,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    suffix = suffix,
    trailing = trailing,
  )
}

@Composable
fun GlorianaTextField(
  text: FieldText,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  readOnly: Boolean = false,
  placeholderSlot: (@Composable () -> Unit)? = null,
  error: String? = null,
  singleLine: Boolean = true,
  minLines: Int = if (singleLine) 1 else MULTI_LINE_LEAST,
  maxLines: Int = if (singleLine) 1 else MULTI_LINE_MOST,
  textStyle: TextStyle = GlorianaTheme.type.material.bodyLarge,
  hidden: Boolean = false,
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
  val selection = TextSelectionColors(colors.accent, colors.accent.copy(alpha = SELECTION_ALPHA))
  val metrics = FieldMetrics.of(GlorianaTheme.widthClass)
  val lineLimits = if (singleLine) SingleLine else MultiLine(minLines, maxLines)
  CompositionLocalProvider(LocalTextSelectionColors provides selection) {
    FieldInput(
      text = text,
      hidden = hidden,
      keyboard = keyboard,
      modifier = modifier
        .then(keyboard.modifier)
        .defaultMinSize(minHeight = metrics.minHeight)
        .semantics { if (error != null) error(error) },
      enabled = enabled,
      readOnly = readOnly,
      textStyle = textStyle.copy(color = colors.text.disabledUnless(enabled)),
      lineLimits = lineLimits,
      interactionSource = interactionSource,
      cursorBrush = SolidColor(if (error != null) colors.dangerText else colors.accent),
      placement = placement,
      frame = fieldFrame(
        state = text.state,
        mask = Bullets.takeIf { hidden },
        enabled = enabled,
        isError = error != null,
        lineLimits = lineLimits,
        interactionSource = interactionSource,
        textStyle = textStyle,
        placeholder = placeholderSlot,
        suffix = suffix,
        trailing = trailing,
      ),
    )
  }
}

@Composable
private fun FieldInput(
  text: FieldText,
  hidden: Boolean,
  keyboard: FormKeyboard,
  enabled: Boolean,
  readOnly: Boolean,
  textStyle: TextStyle,
  lineLimits: TextFieldLineLimits,
  interactionSource: MutableInteractionSource,
  cursorBrush: Brush,
  placement: TextPlacement?,
  frame: TextFieldDecorator,
  modifier: Modifier = Modifier,
) {
  val typing = modifier.reportingUndo(text, editable = enabled && !readOnly).noticingFocus(text)
  if (hidden) {
    BasicSecureTextField(
      state = text.state,
      modifier = typing.readAloudAsBullets(text.state),
      enabled = enabled,
      readOnly = readOnly,
      inputTransformation = text.reportsTyping,
      textStyle = textStyle,
      keyboardOptions = keyboard.options,
      onKeyboardAction = keyboard.onAction,
      interactionSource = interactionSource,
      cursorBrush = cursorBrush,
      decorator = frame,
      textObfuscationMode = TextObfuscationMode.Hidden,
    )
  } else {
    BasicTextField(
      state = text.state,
      modifier = typing,
      enabled = enabled,
      readOnly = readOnly,
      inputTransformation = text.reportsTyping,
      textStyle = textStyle,
      keyboardOptions = keyboard.options,
      onKeyboardAction = keyboard.onAction,
      lineLimits = lineLimits,
      onTextLayout = placement?.let { { laidOut -> it.layout = laidOut } },
      interactionSource = interactionSource,
      cursorBrush = cursorBrush,
      decorator = placement?.placing(frame) ?: frame,
    )
  }
}

private fun TextPlacement.placing(frame: TextFieldDecorator) = TextFieldDecorator { field ->
  frame.Decoration { Box(modifier) { field() } }
}

@Composable
internal fun FieldPlaceholder(text: String, modifier: Modifier = Modifier) {
  Text(text, modifier, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
