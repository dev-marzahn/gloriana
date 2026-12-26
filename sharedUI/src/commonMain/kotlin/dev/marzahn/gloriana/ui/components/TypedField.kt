package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

internal enum class AskToFix { KeepFocus, TakeFocus }

@Stable
internal class TypedField<V>(private val rule: FieldRule<V>, stored: V) {
  private var followed = stored
  private val unanswered = mutableListOf<V>()
  var text by mutableStateOf(rule.show(stored))
    private set
  private var errorAsked by mutableStateOf(false)
  var wantsFocus by mutableStateOf(false)
    private set
  val focus = FocusRequester()

  val read: ReadField<V> get() = rule.read(text)

  val value: V? get() = (read as? ReadField.Value)?.value

  val isBad: Boolean get() = read == ReadField.Bad

  val isEdited: Boolean get() = text != rule.show(followed)

  val showsError: Boolean get() = errorAsked && isBad

  fun typed(value: String): ReadField<V> {
    text = value
    errorAsked = false
    return read.also { if (it is ReadField.Value) unanswered += it.value }
  }

  fun follow(stored: V, edits: UnsavedEdits) {
    val answered = unanswered.indexOf(stored) + 1
    val movedElsewhere = stored != followed && answered == 0
    val replaced = movedElsewhere || edits == UnsavedEdits.Dropped
    followed = stored
    unanswered.subList(0, if (replaced) unanswered.size else answered).clear()
    if (replaced && read != ReadField.Value(stored)) {
      text = rule.show(stored)
      errorAsked = false
    }
  }

  fun askToFix(focusing: AskToFix) {
    errorAsked = true
    if (focusing == AskToFix.TakeFocus) wantsFocus = true
  }

  fun takeAskedFocus() {
    if (!wantsFocus) return
    focus.requestFocus()
    wantsFocus = false
  }
}

@Composable
internal fun <V> rememberTypedField(
  key: Any,
  rule: FieldRule<V>,
  stored: V,
  edits: UnsavedEdits,
  draftNow: () -> V? = { null },
): TypedField<V> {
  val field = remember(key) { TypedField(rule, stored) }
  val currentDraft by rememberUpdatedState(draftNow)
  SideEffect(field, stored, edits) { field.follow(currentDraft() ?: stored, edits) }
  return field
}

internal fun Modifier.focusWhenAsked(field: TypedField<*>): Modifier =
  focusRequester(field.focus).onceLaidOut(field.wantsFocus) { field.takeAskedFocus() }
