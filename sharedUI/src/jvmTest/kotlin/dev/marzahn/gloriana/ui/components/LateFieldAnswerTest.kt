package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.fields.LongTextField
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class LateFieldAnswerTest {
  private var held by mutableStateOf("Harbor")
  private var enabled by mutableStateOf(true)
  private val typed = mutableListOf<String>()

  private fun ComposeUiTest.show(field: @Composable () -> Unit) = setContent {
    GlorianaTheme(WidthClass.Compact) { Column { field() } }
  }

  private fun ComposeUiTest.type(letters: String) {
    onNode(hasSetTextAction()).performTextInput(letters)
    waitForIdle()
  }

  private fun ComposeUiTest.assertShows(text: String) {
    waitForIdle()
    onNode(hasSetTextAction()).assert(expectValue(SemanticsProperties.EditableText, AnnotatedString(text)))
  }

  private fun assertLateAnswersKeepEveryLetter(field: @Composable () -> Unit) = runComposeUiTest {
    show(field)
    type("s")
    type(" at")
    type(" dawn")
    assertShows("Harbors at dawn")

    typed.forEach { answer ->
      held = answer
      assertShows("Harbors at dawn")
    }
  }

  @Test
  fun `a text field keeps every letter its page answers late`() =
    assertLateAnswersKeepEveryLetter { GlorianaTextField(held, typed::add) }

  @Test
  fun `a search field keeps every letter its page answers late`() =
    assertLateAnswersKeepEveryLetter { SearchField(held, typed::add, "Search") }

  @Test
  fun `a long text field keeps every letter its page answers late`() =
    assertLateAnswersKeepEveryLetter {
      LabelledField("Scenario") { LongTextField("Scenario", held, typed::add) }
    }

  @Test
  fun `a search is cleared after its page skipped answers to a letter typed, deleted and typed again`() =
    runComposeUiTest {
      held = ""
      show { SearchField(held, typed::add, "Search") }
      type("a")
      onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Backspace) }
      type("a")
      held = "a"
      waitForIdle()

      onNodeWithContentDescription("Clear search").performClick()
      waitForIdle()
      held = typed.last()

      waitForIdle()
      onNode(hasSetTextAction()).assert(expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
    }

  @Test
  fun `a page that stops taking edits gets its own text back in the field`() = runComposeUiTest {
    show { GlorianaTextField(held, typed::add, enabled = enabled) }
    type("s")

    enabled = false

    waitForIdle()
    onNodeWithText("Harbor").assertExists()
  }
}
