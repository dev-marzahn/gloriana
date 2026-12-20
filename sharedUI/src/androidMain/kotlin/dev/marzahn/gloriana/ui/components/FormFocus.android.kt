package dev.marzahn.gloriana.ui.components

import android.os.Build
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
      val needsPark = !view.isInTouchMode || Build.VERSION.SDK_INT < Build.VERSION_CODES.P
      if (!needsPark || park == null || !park.park()) {
        focusManager.clearFocus()
      }
    }
  }
}
