package dev.marzahn.gloriana.ui.itempages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import dev.marzahn.gloriana.ui.components.onceLaidOut

@Composable
internal fun Modifier.focusOnceWhenNew(isNew: Boolean, focus: FocusRequester): Modifier {
  var focused by rememberSaveable { mutableStateOf(false) }
  return onceLaidOut(isNew, focus) {
    if (isNew && !focused) {
      focused = true
      focus.requestFocus()
    }
  }
}
