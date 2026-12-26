package dev.marzahn.gloriana.ui.presets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.components.DETAIL_HEADER_TAG
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_presets
import dev.marzahn.gloriana.ui.resources.create_preset
import dev.marzahn.gloriana.ui.resources.create_preset_defaults
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.entry_name_error
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.new_preset
import dev.marzahn.gloriana.ui.resources.preset_name_hint
import dev.marzahn.gloriana.ui.resources.preset_no_name
import dev.marzahn.gloriana.ui.resources.preset_panel
import dev.marzahn.gloriana.ui.resources.samplers_imported_without
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.wrapper_persona_description
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
class PresetRenameTest {
  private fun text(key: StringResource, vararg args: Any): String = runBlocking { getString(key, *args) }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitForNone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.tap(key: StringResource) = tap(hasText(text(key)) and hasClickAction())

  private fun ComposeUiTest.openPresets(library: LiveLibrary) {
    setContent {
      Box(Modifier.size(400.dp, 800.dp)) { library.Show { App() } }
    }
    val destination = text(Res.string.destination_library)
    tap((hasText(destination) or hasContentDescription(destination)) and hasClickAction())
    tap(Res.string.library_kind_presets)
    waitFor(hasText("Default"))
  }

  private fun LiveLibrary.presets(): List<PresetSummary> = runBlocking {
    koin.get<PresetRepository>().presets().first()
  }

  private fun LiveLibrary.stored(id: Uuid) = runBlocking {
    assertIs<StoredPreset.Readable>(koin.get<PresetRepository>().preset(id).first()).preset
  }

  @HeavyUi
  @Test
  fun renamingASavedPresetUpdatesTheHeaderEnablesSaveStoresTrimmedAndShowsInTheList() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val defaultId = library.presets().single().id

      tap(hasText("Default") and hasClickAction())
      waitFor(hasText(text(Res.string.preset_panel)))
      waitFor(hasText(text(Res.string.preset_name_hint)))
      val nameField = onAllNodes(hasSetTextAction()).onFirst()
      nameField.assertIsNotFocused()
      onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().assertIsNotEnabled()

      nameField.performTextReplacement("  Late Night Story  ")
      waitFor(hasText("Late Night Story") and !hasSetTextAction())
      onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().assertIsEnabled()

      tap(Res.string.save)
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.stored(defaultId).name == "Late Night Story" }
      waitFor(hasSetTextAction() and hasText("Late Night Story"))
      onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().assertIsNotEnabled()

      tap(hasText(text(Res.string.back_to_presets)) and hasClickAction())
      waitFor(hasText("Late Night Story") and hasClickAction())
      assertEquals(listOf("Late Night Story"), library.presets().map { it.name })
    }
  }

  @HeavyUi
  @Test
  fun aBlankNameShowsTheErrorFocusesTheFieldWritesNothingAndClearsWhenEdited() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val defaultId = library.presets().single().id

      tap(hasText("Default") and hasClickAction())
      waitFor(hasSetTextAction())
      val nameField = onAllNodes(hasSetTextAction()).onFirst()

      nameField.performTextReplacement("   ")
      waitFor(hasTestTag(DETAIL_HEADER_TAG))
      waitFor(hasText("Default") and !hasSetTextAction())
      onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().assertIsEnabled()

      tap(Res.string.save)
      waitFor(hasText(text(Res.string.preset_no_name)))
      nameField.assertIsFocused()
      assertEquals("Default", library.stored(defaultId).name)

      nameField.performTextReplacement("Story Mode")
      waitForNone(hasText(text(Res.string.preset_no_name)))
      waitFor(hasText("Story Mode") and !hasSetTextAction())
    }
  }

  @HeavyUi
  @Test
  fun aNewPresetFromTheDefaultsOpensFocusedAndSelectedAndCanBeRenamedBeforeFirstSave() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      tap(hasContentDescription(text(Res.string.create_preset)) and hasClickAction())
      tap(Res.string.create_preset_defaults)

      val defaultNewName = text(Res.string.new_preset)
      waitFor(hasSetTextAction() and hasText(defaultNewName))
      val nameField = onAllNodes(hasSetTextAction()).onFirst()
      nameField.assertIsFocused()
      val selection = nameField.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
      assertEquals(0, selection.start)
      assertEquals(defaultNewName.length, selection.end)

      nameField.performTextReplacement("Custom Adventure")
      waitFor(hasText("Custom Adventure") and !hasSetTextAction())

      tap(Res.string.save)
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.presets().size == 2 }
      val created = library.presets().last()
      assertEquals("Custom Adventure", created.name)
      assertEquals("Custom Adventure", library.stored(created.id).name)

      tap(hasText(text(Res.string.back_to_presets)) and hasClickAction())
      waitFor(hasText("Custom Adventure") and hasClickAction())
      assertEquals(listOf("Default", "Custom Adventure"), library.presets().map { it.name })
    }
  }

  @HeavyUi
  @Test
  fun savingFromAnEntryChecksEntryFieldsFirstThenPopsBackToShowEmptyPresetName() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val defaultId = library.presets().single().id

      tap(hasText("Default") and hasClickAction())
      waitFor(hasSetTextAction())
      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("")

      val firstEditable = library.stored(defaultId).content.entries.first { !it.filledByApp }
      val entryRow = onAllNodes(hasText(firstEditable.name) and hasClickAction()).onFirst()
      entryRow.performScrollTo().performClick()
      waitFor(hasSetTextAction() and hasText(firstEditable.name))

      onAllNodes(hasSetTextAction() and hasText(firstEditable.name)).onFirst().performTextReplacement("")
      tap(Res.string.save)
      waitFor(hasText(text(Res.string.entry_name_error)))
      assertEquals("Default", library.stored(defaultId).name)

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Updated Entry")
      tap(Res.string.save)
      waitFor(hasText(text(Res.string.preset_no_name)))
      onAllNodes(hasSetTextAction()).onFirst().assertIsFocused()
      assertEquals("Default", library.stored(defaultId).name)
      assertTrue(library.stored(defaultId).content.entries.none { it.name == "Updated Entry" })
    }
  }

  @HeavyUi
  @Test
  fun savingFromAWrapperPopsBackToShowEmptyPresetName() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val defaultId = library.presets().single().id

      tap(hasText("Default") and hasClickAction())
      waitFor(hasSetTextAction())
      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(" ")

      val wrapperRow = onAllNodes(hasText(text(Res.string.wrapper_persona_description)) and hasClickAction()).onFirst()
      wrapperRow.performScrollTo().performClick()
      waitFor(hasSetTextAction())

      tap(Res.string.save)
      waitFor(hasText(text(Res.string.preset_no_name)))
      onAllNodes(hasSetTextAction()).onFirst().assertIsFocused()
      assertEquals("Default", library.stored(defaultId).name)
    }
  }

  @HeavyUi
  @Test
  fun aPushedPagePopsWhenTheSessionRecordsANoNameSaveRefusal() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val defaultId = library.presets().single().id

      tap(hasText("Default") and hasClickAction())
      waitFor(hasSetTextAction())
      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("")

      val firstEditable = library.stored(defaultId).content.entries.first { !it.filledByApp }
      val entryRow = onAllNodes(hasText(firstEditable.name) and hasClickAction()).onFirst()
      entryRow.performScrollTo().performClick()
      waitFor(hasSetTextAction() and hasText(firstEditable.name))

      library.koin.get<PresetCommands>().save(EditedPreset.Stored(defaultId))
      waitFor(hasText(text(Res.string.preset_no_name)))
      onAllNodes(hasSetTextAction()).onFirst().assertIsFocused()
    }
  }

  @Test
  fun showingANewPresetWithoutSupplyingADefaultNameUsesTheLocalizedDefaultName() {
    LiveLibrary.use { library ->
      val viewModel: PresetViewModel = library.viewModel()
      val route = NewPresetRoute(Opening(Uuid.random()))

      val shown = runBlocking(Dispatchers.Main) {
        viewModel.show(route)
        withTimeout(WAIT_MILLIS) { viewModel.state.first { it is PresetPageState.Shown.New } }
      }

      assertEquals(text(Res.string.new_preset), assertIs<PresetPageState.Shown.New>(shown).preset.name)
    }
  }

  @HeavyUi
  @Test
  fun renamingBeforeDismissingImportNotesKeepsTheStoredPresetNameInTheNote() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val defaultId = library.presets().single().id
      library.koin.get<PresetSessions>().importNotes(
        defaultId,
        ImportNotes(
          fileName = "imported.json",
          credentialsSkipped = false,
          samplersDroppedNoConnection = false,
          copyFailed = CopyFailed.ConnectionsUnreadable,
        ),
      )

      tap(hasText("Default") and hasClickAction())
      val expectedNote = text(Res.string.samplers_imported_without, "Default")
      waitFor(hasText(expectedNote, substring = true))

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Renamed Draft")
      waitFor(hasText("Renamed Draft") and !hasSetTextAction())
      onAllNodes(hasText(expectedNote, substring = true)).onFirst().assertIsDisplayed()
    }
  }
}
