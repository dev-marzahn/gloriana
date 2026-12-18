package dev.marzahn.gloriana.ui.presets

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create_preset
import dev.marzahn.gloriana.ui.resources.create_preset_defaults
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.folder_all_presets
import dev.marzahn.gloriana.ui.resources.folder_delete_action
import dev.marzahn.gloriana.ui.resources.folder_make
import dev.marzahn.gloriana.ui.resources.folder_more_for
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.folder_new
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.tags_field_placeholder
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PresetsFoldersAndTagsTest {
  private suspend fun ComposeUiTest.openPresets(library: LiveLibrary) {
    setContent { library.Show { App() } }
    tap(hasContentDescription(getString(Res.string.destination_library)) and hasClickAction())
    tap(hasText(getString(Res.string.library_kind_presets)) and hasClickAction())
    waitFor(hasText(getString(Res.string.folder_all_presets)))
    waitForIdle()
  }

  private suspend fun ComposeUiTest.tap(text: StringResource) = tap(hasText(getString(text)) and hasClickAction())

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitUntilGone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  @Test
  fun presetPageEditsAndSavesTagsCaseInsensitively() = runComposeUiTest {
    LiveLibrary.use { library ->
      val presetRepo = library.koin.get<PresetRepository>()
      val tagRepo = library.koin.get<TagRepository>()
      val ids = library.koin.get<IdFactory>()
      val presetId = runBlocking {
        tagRepo.findOrCreate("Fantasy")
        val id = ids.newId()
        presetRepo.create(Preset(id, "Storyteller", presetRepo.defaultContent()))
        id
      }

      openPresets(library)
      tap(hasText("Storyteller") and hasClickAction())
      waitFor(hasText(getString(Res.string.tags_field_placeholder)))

      val tagsInput = hasSetTextAction() and hasText(getString(Res.string.tags_field_placeholder))
      onAllNodes(tagsInput).onFirst().performTextInput("fantasy")
      onAllNodes(hasSetTextAction() and hasText("fantasy")).onFirst().performImeAction()
      waitFor(hasText("Fantasy"))

      onAllNodes(tagsInput).onFirst().performTextInput("Slow Burn")
      onAllNodes(hasSetTextAction() and hasText("Slow Burn")).onFirst().performImeAction()
      waitFor(hasText("Slow Burn"))

      tap(Res.string.save)
      waitUntil(timeoutMillis = WAIT_MILLIS) {
        runBlocking { tagRepo.currentTagsOf(LibraryItemKind.Preset, presetId).map { it.name }.toSet() } ==
          setOf("Fantasy", "Slow Burn")
      }

      val stored = runBlocking { presetRepo.preset(presetId).first() as StoredPreset.Readable }
      assertEquals(setOf("Fantasy", "Slow Burn"), stored.preset.tags.toSet())
    }
  }

  @Test
  fun browsingAFolderShowsOnlyItsPresetsAndNewPresetJoinsThatFolder() = runComposeUiTest {
    LiveLibrary.use { library ->
      val presetRepo = library.koin.get<PresetRepository>()
      val folderRepo = library.koin.get<FolderRepository>()
      val ids = library.koin.get<IdFactory>()
      runBlocking {
        folderRepo.create(LibraryItemKind.Character, "Characters Only")
        val topId = ids.newId()
        presetRepo.create(Preset(topId, "Top Level Preset", presetRepo.defaultContent()))
        val stories = (folderRepo.create(LibraryItemKind.Preset, "Stories") as FolderCreateResult.Created).folder
        val inStoriesId = ids.newId()
        presetRepo.create(Preset(inStoriesId, "Stories Preset", presetRepo.defaultContent()), folderId = stories.id)
      }

      openPresets(library)
      onNodeWithText("Top Level Preset").assertIsDisplayed()
      onNodeWithText("Stories").assertIsDisplayed()
      onNodeWithText("Stories Preset").assertDoesNotExist()
      onNodeWithText("Characters Only").assertDoesNotExist()

      tap(hasText("Stories") and hasClickAction())
      waitFor(hasText("Stories Preset"))
      onNodeWithText("Top Level Preset").assertDoesNotExist()

      tap(hasContentDescription(getString(Res.string.create_preset)) and hasClickAction())
      tap(Res.string.create_preset_defaults)
      waitFor(hasText("Stories") and hasClickAction())
      val nameField = hasSetTextAction() and hasText("New Preset")
      waitFor(nameField)
      onAllNodes(nameField).onFirst().performTextReplacement("Nested Preset")
      tap(Res.string.save)

      waitUntil(timeoutMillis = WAIT_MILLIS) {
        runBlocking {
          val storiesFolder = folderRepo.folders(LibraryItemKind.Preset).first().single { it.name == "Stories" }
          presetRepo.presetsInFolder(storiesFolder.id).first().any { it.name == "Nested Preset" }
        }
      }
    }
  }

  @Test
  fun movingAPresetIntoAFolderAndDeletingTheFolderMovesItUpWithoutDeleting() = runComposeUiTest {
    LiveLibrary.use { library ->
      val presetRepo = library.koin.get<PresetRepository>()
      val folderRepo = library.koin.get<FolderRepository>()
      val ids = library.koin.get<IdFactory>()
      val presetId = runBlocking {
        val id = ids.newId()
        presetRepo.create(Preset(id, "Mover Preset", presetRepo.defaultContent()))
        id
      }

      openPresets(library)
      tap(hasContentDescription(getString(Res.string.folder_new)) and hasClickAction())
      val folderInput = hasSetTextAction() and hasAnyAncestor(isDialog())
      waitFor(folderInput)
      onAllNodes(folderInput).onFirst().performTextReplacement("Drafts")
      tap(Res.string.folder_make)
      waitFor(hasText("Drafts"))

      onNodeWithContentDescription(getString(Res.string.more_for, "Mover Preset")).performClick()
      tap(Res.string.folder_move_to)
      val draftsTarget = hasText("Drafts") and hasClickAction() and hasAnyAncestor(isDialog())
      tap(draftsTarget)
      waitUntilGone(hasText("Mover Preset"))

      tap(hasText("Drafts") and hasClickAction())
      waitFor(hasText("Mover Preset"))

      onNodeWithContentDescription(getString(Res.string.folder_more_for, "Drafts")).performClick()
      tap(hasText("Delete") and hasClickAction())
      tap(Res.string.folder_delete_action)

      waitFor(hasText("Mover Preset"))
      val remaining = runBlocking { presetRepo.presetsInFolder(null).first() }
      assertTrue(remaining.any { it.id == presetId })
      assertTrue(runBlocking { folderRepo.folders(LibraryItemKind.Preset).first() }.isEmpty())
    }
  }
}
