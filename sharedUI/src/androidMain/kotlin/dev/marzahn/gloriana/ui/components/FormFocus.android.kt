package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView

@Composable
internal actual fun rememberClearFocus(): () -> Unit {
  val focusManager = LocalFocusManager.current
  val view = LocalView.current
  val park = LocalFocusPresses.current?.park
  return remember(focusManager, view, park) {
    {
      if (view.isInTouchMode || park == null || !park.park()) {
        focusManager.clearFocus()
      }
    }
  }
}
