package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester

internal enum class AskToFix { KeepFocus, TakeFocus }

@Stable
internal class TypedNumber<V>(private val rule: NumberRule<V>, stored: V) {
  private var followed = stored
  var text by mutableStateOf(rule.show(stored))
    private set
  private var errorAsked by mutableStateOf(false)
  var wantsFocus by mutableStateOf(false)
    private set
  val focus = FocusRequester()

  val read: ReadNumber<V> get() = rule.read(text)

  val value: V? get() = (read as? ReadNumber.Value)?.value

  val isBad: Boolean get() = read == ReadNumber.Bad

  val showsError: Boolean get() = errorAsked && isBad

  fun typed(value: String): ReadNumber<V> {
    text = value
    errorAsked = false
    return read
  }

  fun follow(stored: V, edits: UnsavedEdits) {
    val storedMoved = stored != followed
    followed = stored
    if ((storedMoved || edits == UnsavedEdits.Dropped) && read != ReadNumber.Value(stored)) {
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
internal fun <V> rememberTypedNumber(key: Any, rule: NumberRule<V>, stored: V, edits: UnsavedEdits): TypedNumber<V> {
  val number = remember(key) { TypedNumber(rule, stored) }
  LaunchedEffect(number, stored, edits) { number.follow(stored, edits) }
  return number
}

@Composable
internal fun FocusWhenAsked(number: TypedNumber<*>) {
  LaunchedEffect(number.wantsFocus) { number.takeAskedFocus() }
}
