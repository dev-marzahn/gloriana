package dev.marzahn.gloriana.ui.setup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.ImportState
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class YouStepSelectionTest {
  @Test
  fun typingOnFirstSetupYouStepReplacesTheStoredNameWithoutDeletingFirst() = runComposeUiTest {
    var typed by mutableStateOf<String?>(null)
    var saved = 0
    setContent {
      val state = SetupState.Shown(
        step = SetupStep.You,
        library = SetupLibrary(connection = null, characters = SetupCharacters.None, personaName = "User"),
        imports = ImportState(),
        resumed = false,
        name = NameEntry(typed = typed),
        picked = null,
      )
      Box(Modifier.size(400.dp, 700.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          YouStep(
            state = state,
            onIntent = { intent ->
              when (intent) {
                is SetupIntent.TypeName -> typed = intent.name
                SetupIntent.SaveName -> saved++
                else -> Unit
              }
            },
            actions = SetupFrameActions({}, {}, {}),
          )
        }
      }
    }
    waitForIdle()

    val field = onNode(hasSetTextAction())
    field.assertIsFocused()
    assertEquals(TextRange(0, 4), field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange))
    assertEquals(ImeAction.Done, field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ImeAction))

    field.performTextInput("Aria")
    waitForIdle()
    assertEquals("Aria", typed)

    field.performImeAction()
    assertEquals(1, saved)
  }
}
