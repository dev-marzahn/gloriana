package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.fields.LongTextField
import dev.marzahn.gloriana.ui.testing.commandKey
import dev.marzahn.gloriana.ui.testing.redoWithinTheFrame
import dev.marzahn.gloriana.ui.testing.strikeWithinTheFrame
import dev.marzahn.gloriana.ui.testing.undoWithinTheFrame
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

private val ReadThePage = Key.F2

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class FieldUndoTest {
  private var text by mutableStateOf("Harbor")
  private val read = mutableListOf<String>()

  private fun assertEveryStepReachesThePageWithinTheFrame(
    field: @Composable (String, (String) -> Unit) -> Unit,
  ) = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Box(
          Modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == ReadThePage) read += text
            false
          },
        ) {
          field(text) { text = it }
        }
      }
    }
    onNode(hasSetTextAction()).requestFocus()
    waitForIdle()
    onNode(hasSetTextAction()).performTextInput("s")
    waitForIdle()

    onNode(hasSetTextAction()).performKeyInput {
      undoWithinTheFrame()
      strikeWithinTheFrame(ReadThePage)
      redoWithinTheFrame()
      strikeWithinTheFrame(ReadThePage)
      undoWithinTheFrame()
      withKeyDown(commandKey) { strikeWithinTheFrame(Key.Y) }
      strikeWithinTheFrame(ReadThePage)
      strikeWithinTheFrame(Key.Backspace)
      undoWithinTheFrame()
      strikeWithinTheFrame(ReadThePage)
    }

    assertEquals(listOf("Harbor", "Harbors", "Harbors", "Harbors"), read.toList())
  }

  @Test
  fun `a text field hands its page an undo and a redo within the frame`() =
    assertEveryStepReachesThePageWithinTheFrame { value, onChange -> GlorianaTextField(value, onChange) }

  @Test
  fun `a search field hands its page an undo and a redo within the frame`() =
    assertEveryStepReachesThePageWithinTheFrame { value, onChange -> SearchField(value, onChange, "Search") }

  @Test
  fun `a long text field hands its page an undo and a redo within the frame`() =
    assertEveryStepReachesThePageWithinTheFrame { value, onChange ->
      LabelledField("Scenario") { LongTextField("Scenario", value, onChange) }
    }
}
