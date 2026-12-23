package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

internal data class FieldEdit(val before: TextFieldValue, val after: TextFieldValue) {
  val newText: String? get() = after.text.takeIf { it != before.text }
}

sealed interface PageAnswer {
  data object AtOnce : PageAnswer

  data class Later(val refusals: Int = 0) : PageAnswer
}

private fun FieldEdit.isAnsweredBy(owned: TextFieldValue): Boolean =
  owned.text == after.text && (newText != null || owned.selection.max == after.selection.max)

private class UnansweredEdits(private var held: TextFieldValue) {
  private val edits = ArrayDeque<FieldEdit>()

  fun add(edit: FieldEdit) {
    edits += edit
  }

  fun takeAnswer(owned: TextFieldValue, awaited: Boolean): Boolean {
    val answered = if (awaited) answeredBy(owned) else null
    held = owned
    if (answered == null) edits.clear() else repeat(answered) { edits.removeFirst() }
    return answered == null
  }

  private fun answeredBy(owned: TextFieldValue): Int? {
    val repeatsHeldText = owned.text == held.text && edits.any { it.newText != null }
    if (owned == held || repeatsHeldText) return 0
    return edits.indexOfFirst { it.isAnsweredBy(owned) }.takeIf { it >= 0 }?.plus(1)
  }
}

@Stable
class FieldText internal constructor(
  initial: TextFieldValue,
  private var onEdit: (FieldEdit) -> Unit,
  private var answer: PageAnswer = PageAnswer.Later(),
) {
  internal val state = TextFieldState(initial.text, initial.selection)
  internal val reportsTyping = InputTransformation { report(TextFieldValue(toString(), selection)) }
  internal val shown: TextFieldValue get() = TextFieldValue(state.text.toString(), state.selection)
  internal var focused by mutableStateOf(false)
  private var known = shown
  private val unanswered = UnansweredEdits(shown)

  internal fun take(step: UndoStep) {
    when (step) {
      UndoStep.Undo -> state.undoState.undo()
      UndoStep.Redo -> state.undoState.redo()
    }
    reportUnlessKnown()
  }

  internal fun enter(value: TextFieldValue) {
    replaceShown(value)
    reportUnlessKnown()
  }

  internal fun selectAll() = enter(shown.copy(selection = TextRange(0, shown.text.length)))

  internal fun follow(
    shown: TextFieldValue,
    owned: TextFieldValue,
    answer: PageAnswer,
    focused: Boolean,
    onEdit: (FieldEdit) -> Unit,
  ) {
    val awaited = focused && answer is PageAnswer.Later && answer == this.answer
    this.answer = answer
    this.onEdit = onEdit
    val unreported = shown != known
    val showsAnswer = unanswered.takeAnswer(owned, awaited)
    when {
      shown == owned.withoutComposition() -> known = shown
      unreported -> report(shown)
      showsAnswer -> {
        replaceShown(owned)
        known = this.shown
      }
    }
  }

  private fun reportUnlessKnown() {
    if (shown != known) report(shown)
  }

  private fun report(edited: TextFieldValue) {
    val edit = FieldEdit(before = known, after = edited)
    known = edited
    unanswered.add(edit)
    onEdit(edit)
  }

  private fun replaceShown(value: TextFieldValue) = state.edit {
    replace(0, length, value.text)
    selection = value.selection
  }
}

private fun TextFieldValue.withoutComposition() = TextFieldValue(text, selection)

internal fun Modifier.noticingFocus(text: FieldText): Modifier = onFocusChanged { text.focused = it.isFocused }

@Composable
internal fun rememberFieldText(
  value: TextFieldValue,
  answer: PageAnswer = PageAnswer.Later(),
  onEdit: (FieldEdit) -> Unit,
): FieldText {
  val field = remember { FieldText(value, onEdit, answer) }
  val shown = field.shown
  val focused = field.focused
  SideEffect { field.follow(shown, value, answer, focused, onEdit) }
  return field
}

@Composable
internal fun rememberFieldText(
  value: String,
  onValueChange: (String) -> Unit,
  answer: PageAnswer = PageAnswer.Later(),
  selectAll: Boolean = false,
): FieldText {
  var edited by remember {
    mutableStateOf(TextFieldValue(value, if (selectAll) TextRange(0, value.length) else TextRange(value.length)))
  }
  val shown = if (edited.text == value) edited else TextFieldValue(value, TextRange(value.length))
  val field = rememberFieldText(shown, answer) { edit ->
    edited = edit.after
    edit.newText?.let(onValueChange)
  }
  LaunchedEffect(selectAll) { if (selectAll) field.selectAll() }
  return field
}
