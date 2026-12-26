package dev.marzahn.gloriana.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.connections.WriteFailure
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class StartOverFocusTest {
  @Test
  fun `starting over takes focus only after it failed`() = runComposeUiTest {
    var state by mutableStateOf(SettingsState(keys = ShownKeys(note = KeysNote.Unreadable(holding = 1))))
    lateinit var inputModeManager: InputModeManager
    setContent {
      inputModeManager = LocalInputModeManager.current
      GlorianaTheme(WidthClass.Compact) { ConnectionNotes(state, pageInDetail = null, onIntent = {}) }
    }
    runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
    val startOver = onNode(hasClickAction())
    startOver.assertIsNotFocused()

    state = SettingsState(
      keys = ShownKeys(note = KeysNote.StartOverFailed(WriteFailure.NothingChanged, holding = 1)),
    )
    waitForIdle()
    startOver.assertIsFocused()
  }
}
