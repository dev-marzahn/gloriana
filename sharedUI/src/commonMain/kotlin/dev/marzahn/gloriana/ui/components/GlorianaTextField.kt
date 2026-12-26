package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.ic_error_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val NoteIcon = ElizabethTokens.iconInline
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
  restingText: String? = null,
) {
  val colors = GlorianaTheme.colors
  val isError = error != null
  val insideLabel = claimHostedFieldLabel()
  TellLabelWhetherEnabled(enabled)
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
  val metrics = FieldMetrics.of(GlorianaTheme.widthClass, labelled = insideLabel != null)
  val textColor = if (isError) colors.onDangerContainer else colors.text
  val shownStyle = textStyle.copy(color = textColor.disabledUnless(enabled))
  val lineLimits = if (singleLine) SingleLine else MultiLine(minLines, maxLines)
  val frame = fieldFrame(
    state = text.state,
    mask = Bullets.takeIf { hidden },
    enabled = enabled,
    isError = isError,
    lineLimits = lineLimits,
    interactionSource = interactionSource,
    textStyle = textStyle,
    label = insideLabel,
    placeholder = placeholderSlot,
    suffix = suffix,
    trailing = trailing,
  )
  CompositionLocalProvider(LocalTextSelectionColors provides selection) {
    FieldInput(
      text = text,
      hidden = hidden,
      keyboard = keyboard,
      modifier = modifier
        .hoverable(interactionSource, enabled)
        .then(keyboard.modifier)
        .defaultMinSize(minHeight = metrics.minHeight)
        .semantics { if (error != null) error(error) },
      enabled = enabled,
      readOnly = readOnly,
      textStyle = shownStyle,
      lineLimits = lineLimits,
      interactionSource = interactionSource,
      cursorBrush = SolidColor(if (isError) colors.danger else colors.accent),
      placement = placement,
      frame = if (restingText == null) frame else frame.resting(restingText, shownStyle, atRest = !focused),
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
  val typing = modifier
    .reportingUndo(text, editable = enabled && !readOnly)
    .noticingFocus(text)
    .keepingItsSurroundingsInView()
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

private fun TextFieldDecorator.resting(text: String, style: TextStyle, atRest: Boolean) = TextFieldDecorator { field ->
  Decoration {
    Box(propagateMinConstraints = true) {
      Box(Modifier.drawWithContent { if (!atRest) drawContent() }, propagateMinConstraints = true) { field() }
      if (atRest) {
        Text(
          text,
          Modifier.clearAndSetSemantics {},
          style = style,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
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
  labelPlace: LabelPlace = LabelPlace.InsideField,
  field: @Composable () -> Unit,
) {
  val shownLabel = if (optional) stringResource(Res.string.field_optional, label) else label
  val end = remember { LabelEnd() }
  end.hostedLabel = shownLabel.takeIf { labelPlace == LabelPlace.InsideField }
  LabelledFieldLayout(
    field = { HostingLabelEnd(end, field) },
    header = {
      if (!end.labelClaimed || end.content != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.weight(1f)) {
            if (!end.labelClaimed) {
              Text(
                shownLabel,
                style = GlorianaTheme.type.material.labelMedium,
                color = fieldLabelColor(end.fieldEnabled, isError = error != null),
              )
            }
          }
          end.Shown()
        }
      }
    },
    note = { FieldNote(hint, error, enabled = end.fieldEnabled) },
    modifier = modifier.keptInViewWhileTypedIn(),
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
  val motion = GlorianaTheme.motion
  val reduced = GlorianaTheme.reducedMotion
  AnimatedContent(
    targetState = error to hint,
    modifier = modifier.animateContentSize(if (reduced) snap() else motion.spatial.fast.spec()),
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
        val color = colors.dangerText.disabledUnless(enabled)
        Icon(painterResource(Res.drawable.ic_error_20), null, Modifier.size(NoteIcon), tint = color)
        Text(shownError, style = type.bodySmall, color = color)
      }
      shownHint != null -> Text(shownHint, style = type.bodySmall, color = colors.textSubtle.disabledUnless(enabled))
    }
  }
}
