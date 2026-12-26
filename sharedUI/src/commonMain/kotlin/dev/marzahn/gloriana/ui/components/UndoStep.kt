package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

internal enum class UndoStep { Undo, Redo }

private val KeyEvent.onlyCommandAndShift: Boolean
  get() = isCommandPressed && !isAltPressed && isCtrlPressed != isMetaPressed

private val KeyEvent.onlyAlt: Boolean
  get() = isAltPressed && !isCtrlPressed && !isMetaPressed && !isShiftPressed

private val KeyEvent.undoStep: UndoStep?
  get() = when {
    key == Key.Z && onlyCommandAndShift -> if (isShiftPressed) UndoStep.Redo else UndoStep.Undo
    key == Key.Y && onlyCommandAndShift && !isShiftPressed -> UndoStep.Redo
    key == Key.Backspace && altBackspaceUndoes && onlyAlt -> UndoStep.Undo
    else -> null
  }

internal fun Modifier.reportingUndo(text: FieldText, editable: Boolean): Modifier = onPreviewKeyEvent { event ->
  val step = event.undoStep.takeIf { editable && event.type == KeyEventType.KeyDown }
  if (step != null) text.take(step)
  step != null
}
