package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalFocusManager

@Composable
internal actual fun rememberClearFocus(): () -> Unit {
  val focusManager = LocalFocusManager.current
  return remember(focusManager) { { focusManager.clearFocus() } }
}
