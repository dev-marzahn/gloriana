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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

internal data class FieldEdit(val before: TextFieldValue, val after: TextFieldValue) {
  val newText: String? get() = after.text.takeIf { it != before.text }
}

@Stable
class FieldText internal constructor(initial: TextFieldValue, private var onEdit: (FieldEdit) -> Unit) {
  internal val state = TextFieldState(initial.text, initial.selection)
  internal val reportsTyping = InputTransformation { report(TextFieldValue(toString(), selection)) }
  internal val shown: TextFieldValue get() = TextFieldValue(state.text.toString(), state.selection)
  private var known = shown

  internal fun take(step: UndoStep) {
    when (step) {
      UndoStep.Undo -> state.undoState.undo()
      UndoStep.Redo -> state.undoState.redo()
    }
    if (shown != known) report(shown)
  }

  internal fun follow(shown: TextFieldValue, owned: TextFieldValue, onEdit: (FieldEdit) -> Unit) {
    this.onEdit = onEdit
    val unreported = shown != known
    when {
      shown == owned.withoutComposition() -> known = shown
      unreported -> report(shown)
      else -> show(owned)
    }
  }

  private fun report(edited: TextFieldValue) {
    val edit = FieldEdit(before = known, after = edited)
    known = edited
    onEdit(edit)
  }

  private fun show(owned: TextFieldValue) {
    state.edit {
      replace(0, length, owned.text)
      selection = owned.selection
    }
    known = shown
  }
}

private fun TextFieldValue.withoutComposition() = TextFieldValue(text, selection)

@Composable
internal fun rememberFieldText(value: TextFieldValue, onEdit: (FieldEdit) -> Unit): FieldText {
  val field = remember { FieldText(value, onEdit) }
  val shown = field.shown
  SideEffect { field.follow(shown, value, onEdit) }
  return field
}

@Composable
internal fun rememberFieldText(
  value: String,
  onValueChange: (String) -> Unit,
  selectAll: Boolean = false,
): FieldText {
  var edited by remember {
    mutableStateOf(TextFieldValue(value, if (selectAll) TextRange(0, value.length) else TextRange(value.length)))
  }
  val shown = if (edited.text == value) edited else TextFieldValue(value, TextRange(value.length))
  LaunchedEffect(selectAll) { if (selectAll) edited = TextFieldValue(value, TextRange(0, value.length)) }
  return rememberFieldText(shown) { edit ->
    edited = edit.after
    edit.newText?.let(onValueChange)
  }
}
