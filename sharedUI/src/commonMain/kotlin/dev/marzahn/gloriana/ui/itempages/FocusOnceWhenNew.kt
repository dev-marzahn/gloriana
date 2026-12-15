package dev.marzahn.gloriana.ui.itempages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester

@Composable
internal fun FocusOnceWhenNew(isNew: Boolean, focus: FocusRequester) {
  var focused by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(isNew, focus) {
    if (isNew && !focused) {
      focused = true
      focus.requestFocus()
    }
  }
}
