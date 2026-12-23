package dev.marzahn.gloriana.ui.summary

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SnippetEditorFocusTest {
  private fun editOf(saved: String) = SnippetEdit(Uuid.random(), savedText = saved, typed = saved)

  @Test
  fun `opening a Snippet focuses its field and so does going to another`() = runComposeUiTest {
    var edit by mutableStateOf(editOf("Pier"))
    lateinit var focusManager: FocusManager
    setContent {
      focusManager = LocalFocusManager.current
      GlorianaTheme(WidthClass.Compact) { SnippetEditor(edit, onIntent = {}) }
    }
    waitForIdle()
    onNode(hasSetTextAction() and hasText("Pier")).assertIsFocused()

    runOnIdle { focusManager.clearFocus(force = true) }
    onNode(hasSetTextAction() and hasText("Pier")).assertIsNotFocused()
    edit = editOf("Lantern")
    waitForIdle()
    onNode(hasSetTextAction() and hasText("Lantern")).assertIsFocused()
  }
}
