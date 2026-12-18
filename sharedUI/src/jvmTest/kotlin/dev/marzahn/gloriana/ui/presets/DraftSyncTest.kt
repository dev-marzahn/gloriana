package dev.marzahn.gloriana.ui.presets

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.FieldRule
import dev.marzahn.gloriana.ui.components.TypedField
import dev.marzahn.gloriana.ui.components.UnsavedEdits
import dev.marzahn.gloriana.ui.components.rememberTypedField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class DraftSyncTest {
  private val route = PresetEntryRoute(PresetRoute(Uuid.random()), Uuid.random())

  private fun fieldAfter(steps: List<Pair<String, String?>>): String {
    var text = ""
    runComposeUiTest {
      var shown by mutableStateOf(steps.first().first)
      var draft by mutableStateOf(steps.first().second)
      var field: MutableState<String>? = null
      setContent { field = rememberDraftText(route, shown, draftNow = { draft }) }
      steps.drop(1).forEach { (nextShown, nextDraft) ->
        waitForIdle()
        draft = nextDraft
        shown = nextShown
      }
      waitForIdle()
      text = checkNotNull(field).value
    }
    return text
  }

  @Test
  fun aFieldFirstShownWhileLoadingTakesTheLoadedValueWhenTheDraftHasNone() {
    assertEquals("4", fieldAfter(listOf("0" to null, "4" to null)))
  }

  @Test
  fun aLoadedDraftValueWinsOverTheShownOne() {
    assertEquals("7", fieldAfter(listOf("0" to null, "4" to "7")))
  }

  @Test
  fun aDiscardedDraftResyncsTheFieldToTheShownValue() {
    assertEquals("4", fieldAfter(listOf("4" to "4", "9" to "9", "4" to null)))
  }

  @Test
  fun aLaggingShownEmissionDoesNotOverwriteFasterEntryNameTyping() = runComposeUiTest {
    var shown by mutableStateOf("Main Prompt")
    var draft by mutableStateOf<String?>("Main Prompt")
    lateinit var field: TypedField<String>
    setContent {
      field = rememberTypedField(route, FieldRule.RequiredName, shown, UnsavedEdits.Held) { draft }
    }
    waitForIdle()

    field.typed("Main Prompt Edited")
    draft = "Main Prompt Edited"
    shown = "Main Prompt E"
    waitForIdle()

    assertEquals("Main Prompt Edited", field.text)
  }
}
