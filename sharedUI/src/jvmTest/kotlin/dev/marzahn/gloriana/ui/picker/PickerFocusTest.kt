package dev.marzahn.gloriana.ui.picker

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.chat.Greeting
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.GreetingPickerDialog
import dev.marzahn.gloriana.ui.chats.StartCharacter
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.uuid.Uuid

private const val SECOND_GREETING = "The lamp was already lit."

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PickerFocusTest {
  private val character = StartCharacter(Uuid.random(), "Ada", listOf("The tide came in.", SECOND_GREETING))
  private var width by mutableStateOf(WidthClass.Expanded)

  private fun ComposeUiTest.openPicker(at: WidthClass) {
    width = at
    setContent {
      GlorianaTheme(width) {
        WithoutSystemBars { GreetingPickerDialog(character, Greeting.First, onPick = {}, onDismiss = {}) }
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.searchField() = onNode(hasSetTextAction())

  @Test
  fun `a picker opened in a wide window has focus in its search field`() = runComposeUiTest {
    openPicker(at = WidthClass.Expanded)

    searchField().assertIsFocused()
  }

  @Test
  fun `a picker opened in a narrow window keeps its focus where it was when the window widens`() = runComposeUiTest {
    openPicker(at = WidthClass.Compact)
    searchField().assertIsNotFocused()
    val row = onNode(hasText(SECOND_GREETING, substring = true) and hasClickAction())
    row.requestFocus()
    row.assertIsFocused()

    width = WidthClass.Expanded
    waitForIdle()

    row.assertIsFocused()
    searchField().assertIsNotFocused()
  }
}
