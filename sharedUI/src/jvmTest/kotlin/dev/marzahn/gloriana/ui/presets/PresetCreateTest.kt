package dev.marzahn.gloriana.ui.presets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.presets.PresetLookup
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.storage.MoveResult
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.files.FilePicker
import dev.marzahn.gloriana.ui.files.FilePickerFactory
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.back_to_presets
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_preset
import dev.marzahn.gloriana.ui.resources.create_preset_defaults
import dev.marzahn.gloriana.ui.resources.create_preset_defaults_text
import dev.marzahn.gloriana.ui.resources.create_preset_import
import dev.marzahn.gloriana.ui.resources.create_preset_import_text
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.discard
import dev.marzahn.gloriana.ui.resources.discard_title
import dev.marzahn.gloriana.ui.resources.import_not_while_another_runs
import dev.marzahn.gloriana.ui.resources.keep_editing
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.new_preset
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.presets_empty
import dev.marzahn.gloriana.ui.resources.presets_empty_text
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.wrapper_persona_description
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.hasUnheardCopy
import dev.marzahn.gloriana.ui.testing.rememberUnstoredMoves
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
class PresetCreateTest {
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

  private fun ComposeUiTest.tapAddPreset() =
    tap(hasContentDescription(text(Res.string.create_preset)) and hasClickAction())

  private fun ComposeUiTest.openPresets(library: LiveLibrary, expanded: Boolean = false) {
    setContent {
      val size = if (expanded) Modifier.size(960.dp, 720.dp) else Modifier.size(400.dp, 800.dp)
      Box(size) { library.Show { App() } }
    }
    val destination = text(Res.string.destination_library)
    tap((hasText(destination) or hasContentDescription(destination)) and hasClickAction())
    tap(Res.string.library_kind_presets)
    waitFor(hasText("Default"))
  }

  private fun ComposeUiTest.assertBothCreateRowsShown() {
    waitFor(hasText(text(Res.string.create_preset_import)))
    waitFor(hasText(text(Res.string.create_preset_import_text)))
    waitFor(hasText(text(Res.string.create_preset_defaults)))
    waitFor(hasText(text(Res.string.create_preset_defaults_text)))
  }

  private fun LiveLibrary.presets(): List<PresetSummary> = runBlocking {
    koin.get<PresetRepository>().presets().first()
  }

  private fun LiveLibrary.stored(id: Uuid) = runBlocking {
    assertIs<StoredPreset.Readable>(koin.get<PresetRepository>().preset(id).first()).preset
  }

  private fun LiveLibrary.defaultId(): Uuid = runBlocking {
    checkNotNull(koin.get<PresetLookup>().default().first { it != null })
  }

  @Test
  fun createButtonAndAddRowOpenSheetAndImportOpensPicker() = runComposeUiTest {
    LiveLibrary.use { library ->
      var pickedChoice: FileChoice? = null
      library.koin.declare<FilePickerFactory>(
        FilePickerFactory { choice, _ -> FilePicker { pickedChoice = choice } },
      )
      openPresets(library)

      tapAddPreset()
      assertBothCreateRowsShown()
      tap(Res.string.create_preset_import)
      waitForNone(hasText(text(Res.string.create_preset_import)))
      assertNotNull(pickedChoice)

      val addRow = onAllNodes(hasText(text(Res.string.create_preset)) and hasClickAction()).onFirst()
      addRow.performScrollTo().performClick()
      assertBothCreateRowsShown()
    }
  }

  @Test
  fun expandedTopBarCreateOpensDialogWithCancelButton() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library, expanded = true)

      tapAddPreset()
      assertBothCreateRowsShown()
      tap(Res.string.cancel)
      waitForNone(hasText(text(Res.string.create_preset_import)))
    }
  }

  @Test
  fun emptyStateReadsWithDefaultsCopyAndCreateOpensTheSheet() = runComposeUiTest {
    val moves = UserOrderMoves(
      CoroutineScope(Dispatchers.Unconfined),
      { _, _ -> MoveResult.Moved },
      emptyFlow(),
      PresetSummary::id,
    )
    val navigator = ShellNavigator(
      Destination.entries.associateWith { mutableListOf(it.root) },
      mutableStateOf(Destination.Library),
      mutableStateOf(LibraryKind.Presets),
    )
    setContent {
      var creating by remember { mutableStateOf(false) }
      CompositionLocalProvider(LocalShellNavigator provides navigator) {
        GlorianaTheme(WidthClass.Compact) {
          PresetsContent(
            state = PresetsState(
              listing = Listing.Loaded(emptyList(), defaultId = null),
              imports = PresetImportState(),
              otherImportRunning = true,
            ),
            actions = PresetsActions(onCreate = { creating = true }),
            shown = RowsShown(null, null),
            kindPicker = {},
            moves = moves,
          )
          if (creating) {
            CreatePresetSheet(
              onImport = {},
              onFromDefaults = {},
              onDismiss = { creating = false },
              importDisabled = true,
            )
          }
        }
      }
    }

    onAllNodes(hasText(text(Res.string.presets_empty))).onFirst().assertIsDisplayed()
    onAllNodes(hasText(text(Res.string.presets_empty_text))).onFirst().assertIsDisplayed()
    assertEquals(
      "A Preset decides what is sent to the model, and in what order. " +
        "Import one from SillyTavern, or start from the defaults.",
      text(Res.string.presets_empty_text),
    )

    tap(Res.string.add)
    assertBothCreateRowsShown()
    onAllNodes(hasText(text(Res.string.create_preset_import)) and hasClickAction()).onFirst().assertIsNotEnabled()
    waitFor(hasText(text(Res.string.import_not_while_another_runs)))
    onAllNodes(hasText(text(Res.string.create_preset_defaults)) and hasClickAction()).onFirst().assertIsEnabled()
  }

  @Test
  fun fromTheDefaultsOpensUnsavedAndSaveAddsAtEndAsNonDefaultAndSecondIsSeparate() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val defaultId = library.defaultId()
      val shipped = library.stored(defaultId)

      tapAddPreset()
      tap(Res.string.create_preset_defaults)

      val newPresetName = text(Res.string.new_preset)
      waitFor(hasText(newPresetName))
      waitFor(hasText(text(Res.string.not_saved_yet)))
      val moreMatcher = hasContentDescription(text(Res.string.more_for, newPresetName))
      assertEquals(0, onAllNodes(moreMatcher).fetchSemanticsNodes().size)
      onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().assertIsEnabled()
      waitFor(hasText("Main Prompt"))
      assertEquals(listOf(defaultId), library.presets().map { it.id })

      val personaWrapper =
        onAllNodes(hasText(text(Res.string.wrapper_persona_description)) and hasClickAction()).onFirst()
      personaWrapper.performScrollTo().performClick()
      waitFor(hasSetTextAction() and hasText("{{persona}}"))
      tap(hasContentDescription(newPresetName) and hasClickAction())
      waitFor(hasText(text(Res.string.not_saved_yet)))

      onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().performScrollTo().performClick()
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.presets().size == 2 }
      waitForNone(hasText(text(Res.string.not_saved_yet)))
      waitFor(hasContentDescription(text(Res.string.more_for, newPresetName)))

      val afterFirst = library.presets()
      val firstNewId = afterFirst.last().id
      assertEquals(listOf(defaultId, firstNewId), afterFirst.map { it.id })
      assertEquals(defaultId, library.defaultId())
      val savedFirst = library.stored(firstNewId)
      assertEquals(newPresetName, savedFirst.name)
      assertEquals(shipped.content.wrappers, savedFirst.content.wrappers)
      assertEquals(
        shipped.content.entries.map { it.identifier to it.text },
        savedFirst.content.entries.map { it.identifier to it.text },
      )

      tap(hasContentDescription(text(Res.string.back_to_presets)) and hasClickAction())
      waitFor(hasText("Default"))
      tapAddPreset()
      tap(Res.string.create_preset_defaults)
      waitFor(hasText(text(Res.string.not_saved_yet)))
      tap(Res.string.save)
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.presets().size == 3 }

      val afterSecond = library.presets()
      val secondNewId = afterSecond.last().id
      assertNotEquals(firstNewId, secondNewId)
      assertEquals(listOf(defaultId, firstNewId, secondNewId), afterSecond.map { it.id })
      assertEquals(defaultId, library.defaultId())
    }
  }

  @Test
  fun leavingNewPresetUnchangedAsksNothingAndChangedAsksToDiscard() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val defaultId = library.defaultId()

      tapAddPreset()
      tap(Res.string.create_preset_defaults)
      waitFor(hasText(text(Res.string.not_saved_yet)))

      tap(hasContentDescription(text(Res.string.back_to_presets)) and hasClickAction())
      waitForNone(hasText(text(Res.string.not_saved_yet)))
      assertEquals(0, onAllNodes(hasText(text(Res.string.discard_title))).fetchSemanticsNodes().size)
      assertEquals(listOf(defaultId), library.presets().map { it.id })

      tapAddPreset()
      tap(Res.string.create_preset_defaults)
      waitFor(hasText(text(Res.string.not_saved_yet)))

      onAllNodes(isToggleable()).onFirst().performClick()
      tap(hasContentDescription(text(Res.string.back_to_presets)) and hasClickAction())
      waitFor(hasText(text(Res.string.discard_title)))
      waitFor(hasText(text(Res.string.changes_not_saved, text(Res.string.new_preset))))

      tap(Res.string.keep_editing)
      waitForNone(hasText(text(Res.string.discard_title)))
      waitFor(hasText(text(Res.string.not_saved_yet)))

      tap(hasContentDescription(text(Res.string.back_to_presets)) and hasClickAction())
      waitFor(hasText(text(Res.string.discard_title)))
      tap(Res.string.discard)
      waitForNone(hasText(text(Res.string.not_saved_yet)))
      assertEquals(listOf(defaultId), library.presets().map { it.id })
    }
  }

  @Test
  fun savingNewPresetFromEntryPageSavesAndSwapsParentRouteWhenReturning() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val newPresetName = text(Res.string.new_preset)

      tapAddPreset()
      tap(Res.string.create_preset_defaults)
      waitFor(hasText(text(Res.string.not_saved_yet)))

      tap(hasText("Main Prompt") and hasClickAction())
      waitFor(hasText("Entry 1 of 12 in $newPresetName"))
      onAllNodes(hasSetTextAction())[1].performScrollTo().performTextReplacement("Custom opening prompt.")
      onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().performScrollTo().performClick()

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.presets().size == 2 }
      val savedId = library.presets().last().id
      assertEquals("Custom opening prompt.", library.stored(savedId).content.entries.first().text)
      assertEquals("{{persona}}", library.stored(savedId).content.wrappers[WrapperPrompt.PersonaDescription])

      tap(hasContentDescription(newPresetName) and hasClickAction())
      waitForNone(hasText(text(Res.string.not_saved_yet)))
      waitFor(hasContentDescription(text(Res.string.more_for, newPresetName)))
    }
  }

  @Test
  fun presetsTitleButtonAndEmptyPrimaryReadAdd() = runComposeUiTest {
    var empty by mutableStateOf(false)
    setContent {
      GlorianaTheme(WidthClass.of(360.dp)) {
        val navigator = rememberShellNavigator(Destination.Library)
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          val listing = if (empty) Listing.Loaded(emptyList(), defaultId = null) else Listing.Loading
          PresetsContent(
            PresetsState(listing, PresetImportState(), otherImportRunning = false),
            PresetsActions(),
            RowsShown.None,
            {},
            rememberUnstoredMoves(),
          )
        }
      }
    }

    onNode(hasContentDescription(text(Res.string.create_preset)) and hasClickAction())
      .assertIsDisplayed()
      .assert(hasUnheardCopy(text(Res.string.add)))
    onAllNodes(hasUnheardCopy(text(Res.string.create))).assertCountEquals(0)

    runOnIdle { empty = true }
    waitForIdle()
    onNode(hasText(text(Res.string.add)) and hasClickAction()).assertIsDisplayed()
    onAllNodes(hasText(text(Res.string.create))).assertCountEquals(0)
  }
}
