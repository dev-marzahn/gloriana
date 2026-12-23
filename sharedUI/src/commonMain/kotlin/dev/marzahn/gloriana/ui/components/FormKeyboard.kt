package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction

internal class FormKeyboard(
  val options: KeyboardOptions,
  val onAction: KeyboardActionHandler,
  val modifier: Modifier,
)

private class ResolvedKeyboard(
  val options: KeyboardOptions,
  val action: (() -> Unit)?,
  val onEnter: (() -> Unit)?,
)

@Composable
internal fun rememberFieldKeyboardBinding(
  focused: Boolean,
  singleLine: Boolean,
  editable: Boolean,
  options: KeyboardOptions,
  actions: KeyboardActions,
): FormKeyboard {
  val focusRequester = remember { FocusRequester() }
  val focusManager = LocalFocusManager.current
  val clearFocus = rememberClearFocus()
  val keyboardController = LocalSoftwareKeyboardController.current
  val onFieldEscape = LocalFieldEscape.current
  val registration = rememberFormFieldRegistration(active = editable) { focusRequester.requestFocus() }
  ClearFocusWhenImeCloses(focused)
  val closeKeyboard = {
    keyboardController?.hide()
    clearFocus()
  }
  val actionScope = formKeyboardActionScope(focusManager, registration.focusNext, closeKeyboard)
  val resolved = resolveKeyboard(
    singleLine = singleLine,
    editable = editable,
    hasNext = registration.hasNext,
    options = options,
    actions = actions,
    actionScope = actionScope,
    onNext = registration.focusNext,
    onClose = closeKeyboard,
  )
  val modifier = registration.modifier
    .claimFocusPress(LocalFocusPresses.current)
    .focusRequester(focusRequester)
    .fieldKeys(focused, resolved.onEnter) { onFieldEscape(clearFocus) }
  val onAction = KeyboardActionHandler { performDefault -> (resolved.action ?: performDefault)() }
  return FormKeyboard(resolved.options, onAction, modifier)
}

private fun formKeyboardActionScope(
  focusManager: FocusManager,
  onNext: () -> Unit,
  onClose: () -> Unit,
): KeyboardActionScope = object : KeyboardActionScope {
  override fun defaultKeyboardAction(imeAction: ImeAction) {
    when (imeAction) {
      ImeAction.Next -> onNext()
      ImeAction.Previous -> focusManager.moveFocus(FocusDirection.Previous)
      ImeAction.Done -> onClose()
      else -> Unit
    }
  }
}

private fun resolveKeyboard(
  singleLine: Boolean,
  editable: Boolean,
  hasNext: Boolean,
  options: KeyboardOptions,
  actions: KeyboardActions,
  actionScope: KeyboardActionScope,
  onNext: () -> Unit,
  onClose: () -> Unit,
): ResolvedKeyboard {
  if (!singleLine || !editable) {
    return ResolvedKeyboard(options, actionFor(options.imeAction, actions, actionScope), onEnter = null)
  }
  val imeAction = resolvedImeAction(options.imeAction, hasNext)
  val resolvedOptions = if (imeAction == options.imeAction) options else options.copy(imeAction = imeAction)
  val action = actionFor(imeAction, actionsFor(imeAction, actions, onNext, onClose), actionScope)
  return ResolvedKeyboard(resolvedOptions, action, onEnter = action)
}

private fun resolvedImeAction(explicit: ImeAction, hasNext: Boolean): ImeAction = when {
  explicit != ImeAction.Unspecified -> explicit
  hasNext -> ImeAction.Next
  else -> ImeAction.Done
}

private fun actionsFor(
  imeAction: ImeAction,
  actions: KeyboardActions,
  onNext: () -> Unit,
  onClose: () -> Unit,
): KeyboardActions = when (imeAction) {
  ImeAction.Next -> if (actions.onNext == null) actions.withNext(onNext) else actions
  ImeAction.Done -> if (actions.onDone == null) actions.withDone(onClose) else actions
  ImeAction.Search -> if (actions.onSearch == null) actions.withSearch(onClose) else actions
  else -> actions
}

private fun actionFor(
  imeAction: ImeAction,
  actions: KeyboardActions,
  scope: KeyboardActionScope,
): (() -> Unit)? {
  val configured: (KeyboardActionScope.() -> Unit)? = when (imeAction) {
    ImeAction.Next -> actions.onNext
    ImeAction.Done -> actions.onDone
    ImeAction.Search -> actions.onSearch
    ImeAction.Go -> actions.onGo
    ImeAction.Send -> actions.onSend
    ImeAction.Previous -> actions.onPrevious
    else -> null
  }
  return configured?.let { action -> { action(scope) } }
}

private fun Modifier.fieldKeys(
  focused: Boolean,
  onEnter: (() -> Unit)?,
  onEscape: () -> Boolean,
): Modifier = onPreviewKeyEvent { event ->
  if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
  when {
    event.key == Key.Escape && focused -> onEscape()
    onEnter != null && (event.key == Key.Enter || event.key == Key.NumPadEnter) -> {
      onEnter()
      true
    }
    else -> false
  }
}

private fun KeyboardActions.withNext(next: () -> Unit) = KeyboardActions(
  onDone = onDone,
  onGo = onGo,
  onNext = { next() },
  onPrevious = onPrevious,
  onSearch = onSearch,
  onSend = onSend,
)

private fun KeyboardActions.withDone(done: () -> Unit) = KeyboardActions(
  onDone = { done() },
  onGo = onGo,
  onNext = onNext,
  onPrevious = onPrevious,
  onSearch = onSearch,
  onSend = onSend,
)

private fun KeyboardActions.withSearch(search: () -> Unit) = KeyboardActions(
  onDone = onDone,
  onGo = onGo,
  onNext = onNext,
  onPrevious = onPrevious,
  onSearch = { search() },
  onSend = onSend,
)
