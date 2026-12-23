package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.keys.NewPassphraseProblem
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test

private const val ATTEMPTS = 2

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PassphraseFocusTest {
  private fun ComposeUiTest.show(content: @Composable () -> Unit) = setContent {
    GlorianaTheme(WidthClass.Compact) {
      Box(Modifier.size(400.dp, 760.dp)) { content() }
    }
  }

  private val enabledOrDisabledField = SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)

  private fun ComposeUiTest.field(index: Int) = onAllNodes(enabledOrDisabledField)[index]

  @Test
  fun `every wrong current passphrase takes focus back to its field`() = runComposeUiTest {
    val typing = ChangePassphrase()
    var state by mutableStateOf(typing)
    show { PassphraseContent(state, onBack = {}, onIntent = {}) }
    val current = field(0)
    val again = field(2)

    repeat(ATTEMPTS) {
      state = typing
      waitForIdle()
      again.requestFocus()
      current.assertIsNotFocused()

      state = typing.copy(entry = NewPassphraseEntry(step = EntryStep.Busy))
      waitForIdle()
      state = typing.copy(currentWrong = true)
      waitForIdle()
      current.assertIsFocused()
    }
  }

  @Test
  fun `a refused new passphrase focuses the field to fix`() = runComposeUiTest {
    val typing = NewPassphraseEntry()
    var entry by mutableStateOf(typing)
    show { NewPassphraseFields(entry, "New passphrase", NewPassphraseActions({}, {}, {})) }
    val passphrase = field(0)
    val again = field(1)

    repeat(ATTEMPTS) {
      entry = typing
      waitForIdle()
      again.requestFocus()

      entry = typing.copy(problem = NewPassphraseProblem.TooShort)
      waitForIdle()
      passphrase.assertIsFocused()

      entry = typing.copy(problem = NewPassphraseProblem.Mismatch)
      waitForIdle()
      again.assertIsFocused()
    }
  }

  @Test
  fun `every wrong unlock passphrase takes focus back to its field`() = runComposeUiTest {
    var entry by mutableStateOf(UnlockEntry())
    lateinit var focusManager: FocusManager
    show {
      focusManager = LocalFocusManager.current
      UnlockField(entry, UnlockActions(onType = {}, onUnlock = {}, onOpenReset = {}))
    }
    waitForIdle()
    field(0).assertIsFocused()

    repeat(ATTEMPTS) {
      entry = UnlockEntry(step = UnlockStep.Checking)
      runOnIdle { focusManager.clearFocus(force = true) }
      field(0).assertIsNotFocused()

      entry = UnlockEntry(step = UnlockStep.Wrong)
      waitForIdle()
      field(0).assertIsFocused()
    }
  }
}
