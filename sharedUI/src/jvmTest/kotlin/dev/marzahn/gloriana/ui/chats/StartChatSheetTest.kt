package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Greeting
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.picker_picked
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class StartChatSheetTest {
  private val personaId = Uuid.random()
  private val presetId = Uuid.random()
  private val connectionId = Uuid.random()
  private val character = StartCharacter(Uuid.random(), "Ada", listOf("Hello."))
  private val actions = StartChatActions(onPickerOpen = {}, onStart = {}, onCancel = {})

  private fun pickerItems(vararg entries: Pair<Uuid, String>, defaultId: Uuid? = presetId): List<PickerItem> {
    val markedDefaultId = entries.toList().markedDefaultId(
      defaultId,
      Pair<Uuid, String>::first,
      Pair<Uuid, String>::second,
    )
    return entries.map { (id, name) -> PickerItem(id, name, line = null, showDefaultMark = id == markedDefaultId) }
  }

  private fun readyWithPresets(presets: List<PickerItem>, pickedPresetId: Uuid = presetId) = StartChatState.Ready(
    character = character,
    lists = ChoiceLists(
      personas = listOf(PickerItem(personaId, "Wren", line = null, showDefaultMark = true)),
      presets = presets,
      connections = listOf(PickerItem(connectionId, "Home", line = "m · h", showDefaultMark = true)),
    ),
    picks = StartPicks(
      greeting = Greeting.First,
      ids = Picks(personaId = personaId, presetId = pickedPresetId, connectionId = connectionId),
    ),
    starting = false,
    note = null,
    knownNames = emptyMap(),
  )

  @Test
  fun aDefaultPresetNamedDefaultShowsNoDefaultMark() = runComposeUiTest {
    val presets = pickerItems(presetId to "Default", Uuid.random() to "Storyteller")
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Column(Modifier.size(400.dp, 800.dp)) {
          StartChatContent(readyWithPresets(presets), actions)
        }
      }
    }

    val presetRow = onNode(hasClickAction() and hasText("Preset")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    assertEquals(listOf("Preset", "Default"), presetRow)
  }

  @Test
  fun aDefaultPresetNamedDefaultIgnoringCaseAndWhitespaceShowsNoDefaultMark() = runComposeUiTest {
    val presets = pickerItems(presetId to " default ")
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Column(Modifier.size(400.dp, 800.dp)) {
          StartChatContent(readyWithPresets(presets), actions)
        }
      }
    }

    val presetRow = onNode(hasClickAction() and hasText("Preset")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    assertEquals(listOf("Preset", " default "), presetRow)
  }

  @Test
  fun aDefaultPresetNamedDefaultKeepsItsMarkWhenAnotherPresetSharesThatName() = runComposeUiTest {
    val presets = pickerItems(presetId to "Default", Uuid.random() to "default")
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Column(Modifier.size(400.dp, 800.dp)) {
          StartChatContent(readyWithPresets(presets), actions)
        }
      }
    }

    val presetRow = onNode(hasClickAction() and hasText("Preset")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    assertEquals(listOf("Preset", "Default", "Default"), presetRow)
  }

  @Test
  fun thePickerHidesTheDefaultMarkForASoleDefaultPresetAndKeepsItForDuplicates() {
    val sole = pickerItems(presetId to "Default", Uuid.random() to "Storyteller")
    val duplicated = pickerItems(presetId to "Default", Uuid.random() to "default")

    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.Compact) {
          Column(Modifier.size(400.dp, 800.dp)) {
            ChoicePicker(
              PickerChoices(PickerKind.Preset, sole, currentId = null, Res.string.picker_picked),
              PickerExit.Back,
              onPick = {},
              onExit = {},
            )
          }
        }
      }
      val defaultRow = onNode(hasClickAction() and hasText("Default")).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
      assertEquals(listOf("Default"), defaultRow)
    }

    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.Compact) {
          Column(Modifier.size(400.dp, 800.dp)) {
            ChoicePicker(
              PickerChoices(PickerKind.Preset, duplicated, currentId = null, Res.string.picker_picked),
              PickerExit.Back,
              onPick = {},
              onExit = {},
            )
          }
        }
      }
      val defaultRow = onNode(hasClickAction() and hasText("Default")).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
      val duplicateRow = onNode(hasClickAction() and hasText("default")).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
      assertEquals(listOf("Default", "Default"), defaultRow)
      assertEquals(listOf("default"), duplicateRow)
    }
  }
}
