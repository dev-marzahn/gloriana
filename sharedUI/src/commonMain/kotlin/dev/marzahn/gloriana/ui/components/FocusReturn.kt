package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.WindowInfo
import kotlinx.coroutines.flow.first

internal fun Modifier.unfocusableUnless(takesFocus: Boolean): Modifier =
  if (takesFocus) this else focusProperties { canFocus = false }

internal suspend fun WindowInfo.awaitFocus() {
  snapshotFlow { isWindowFocused }.first { it }
  withFrameNanos {}
}

internal suspend fun FocusRequester.focusOnceWindowFocused(window: WindowInfo, keyboard: SoftwareKeyboardController?) {
  window.awaitFocus()
  requestFocus()
  keyboard?.show()
}
