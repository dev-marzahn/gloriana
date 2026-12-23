package dev.marzahn.gloriana.ui.characters

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import dev.marzahn.gloriana.ui.components.focusOnceLaidOut

@Composable
internal fun Modifier.focusFirstForKeyboard(): Modifier =
  focusOnceLaidOut(wanted = LocalInputModeManager.current.inputMode == InputMode.Keyboard)
