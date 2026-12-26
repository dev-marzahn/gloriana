package dev.marzahn.gloriana.ui.summary

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.KeyInjectionScope
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.commandKey
import dev.marzahn.gloriana.ui.testing.redoWithinTheFrame
import dev.marzahn.gloriana.ui.testing.strikeWithinTheFrame
import dev.marzahn.gloriana.ui.testing.undoWithinTheFrame
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SnippetUndoTest {
  private var edit by mutableStateOf(SnippetEdit(Uuid.random(), savedText = "Pier", typed = "Harbor"))
  private val intents = mutableListOf<SummaryIntent>()

  private fun ComposeUiTest.typeHarbors() {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        SnippetEditor(edit) { intent ->
          intents += intent
          if (intent is SummaryIntent.TypeEdit) edit = edit.copy(typed = intent.text)
        }
      }
    }
    waitForIdle()
    onNode(hasSetTextAction()).performTextInput("s")
    waitForIdle()
    assertEquals("Harbors", edit.typed)
  }

  private fun ComposeUiTest.intentsFrom(keys: KeyInjectionScope.() -> Unit): List<SummaryIntent> {
    intents.clear()
    onNode(hasSetTextAction()).performKeyInput(keys)
    waitForIdle()
    return intents.toList()
  }

  private fun KeyInjectionScope.save() = withKeyDown(commandKey) { strikeWithinTheFrame(Key.Enter) }

  private fun KeyInjectionScope.cancel() = repeat(2) { strikeWithinTheFrame(Key.Escape) }

  @Test
  fun `saving in the frame of an undo or redo saves the text it left`() = runComposeUiTest {
    typeHarbors()

    val undone = intentsFrom {
      undoWithinTheFrame()
      save()
    }
    val redone = intentsFrom {
      redoWithinTheFrame()
      save()
    }

    assertEquals(listOf(SummaryIntent.TypeEdit("Harbor"), SummaryIntent.SaveEdit), undone)
    assertEquals(listOf(SummaryIntent.TypeEdit("Harbors"), SummaryIntent.SaveEdit), redone)
  }

  @Test
  fun `cancelling in the frame of an undo acts on the undone text`() = runComposeUiTest {
    typeHarbors()

    val undone = intentsFrom {
      undoWithinTheFrame()
      cancel()
    }

    assertEquals(listOf(SummaryIntent.TypeEdit("Harbor"), SummaryIntent.CancelEdit), undone)
  }

  @Test
  fun `saving in the frame of a deletion and its undo saves the text without the deletion`() = runComposeUiTest {
    typeHarbors()

    val restored = intentsFrom {
      strikeWithinTheFrame(Key.Backspace)
      undoWithinTheFrame()
      save()
    }

    assertEquals(
      listOf(SummaryIntent.TypeEdit("Harbor"), SummaryIntent.TypeEdit("Harbors"), SummaryIntent.SaveEdit),
      restored,
    )
  }
}
