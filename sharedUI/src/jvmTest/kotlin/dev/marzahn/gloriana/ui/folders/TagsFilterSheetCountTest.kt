package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.filter_by_tags_show_characters
import dev.marzahn.gloriana.ui.resources.filter_by_tags_show_lorebooks
import dev.marzahn.gloriana.ui.resources.filter_by_tags_show_personas
import dev.marzahn.gloriana.ui.resources.filter_by_tags_title
import dev.marzahn.gloriana.ui.resources.filter_tags
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertIs

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class TagsFilterSheetCountTest {
  private fun text(key: StringResource) = runBlocking { getString(key) }

  private fun plural(key: PluralStringResource, count: Int) = runBlocking { getPluralString(key, count, count) }

  private fun ComposeUiTest.waitForText(expected: String) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitForTagsChip(state: StringResource) {
    val chip = hasText(text(Res.string.filter_tags)) and hasStateDescription(text(state))
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(chip).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.openTagsPicker() {
    waitForTagsChip(Res.string.details_collapsed)
    onNodeWithText(text(Res.string.filter_tags)).performClick()
    waitForText(text(Res.string.filter_by_tags_title))
    waitForTagsChip(Res.string.details_expanded)
  }

  private fun ComposeUiTest.openLibraryKind(library: LiveLibrary, kind: LibraryKind) {
    setContent {
      library.Show {
        val navigator = rememberShellNavigator(Destination.Library)
        SideEffect(navigator) {
          if (kind != LibraryKind.Characters) navigator.showLibraryKind(kind)
        }
        Box(Modifier.size(412.dp, 900.dp)) {
          GlorianaApp(
            navigator = navigator,
            entryProvider = koinEntryProvider(),
            escapeKey = EscapeKey(),
          )
        }
      }
    }
  }

  @Test
  fun charactersTagsSheetCountsVisibleListWithNoTagTicked() = runComposeUiTest {
    LiveLibrary.use { library ->
      runBlocking {
        val tags = library.koin.get<TagRepository>()
        val folders = library.koin.get<FolderRepository>()
        val mara = library.importedCharacter("Mara")
        val orin = library.importedCharacter("Orin")
        val vesh = library.importedCharacter("Vesh")
        library.importedCharacter("Tala")
        tags.replaceTagNames(LibraryItemKind.Character, mara, listOf("Fantasy"))
        val stories = assertIs<FolderCreateResult.Created>(
          folders.create(LibraryItemKind.Character, "Stories", parentId = null),
        ).folder
        val nested = assertIs<FolderCreateResult.Created>(
          folders.create(LibraryItemKind.Character, "Nested", parentId = stories.id),
        ).folder
        folders.moveItem(LibraryItemKind.Character, mara, stories.id)
        folders.moveItem(LibraryItemKind.Character, orin, stories.id)
        folders.moveItem(LibraryItemKind.Character, vesh, nested.id)
      }

      openLibraryKind(library, LibraryKind.Characters)
      waitForText("Tala")

      openTagsPicker()
      onNodeWithText(plural(Res.plurals.filter_by_tags_show_characters, 1)).assertIsDisplayed()
      onNodeWithText(plural(Res.plurals.filter_by_tags_show_characters, 1)).performClick()
      waitForTagsChip(Res.string.details_collapsed)

      waitForText("Stories")
      onAllNodes(hasText("Stories") and hasClickAction()).onFirst().performClick()
      waitForText("Mara")

      openTagsPicker()
      onNodeWithText(plural(Res.plurals.filter_by_tags_show_characters, 2)).assertIsDisplayed()
    }
  }

  @Test
  fun personasTagsSheetCountsVisibleListWithNoTagTicked() = runComposeUiTest {
    LiveLibrary.use { library ->
      runBlocking {
        val personas = library.koin.get<PersonaRepository>()
        val tags = library.koin.get<TagRepository>()
        val folders = library.koin.get<FolderRepository>()
        val ids = library.koin.get<IdFactory>()
        val rowan = ids.newId()
        val lira = ids.newId()
        personas.create(rowan, PersonaFields(name = "Rowan"), folderId = null)
        personas.create(lira, PersonaFields(name = "Lira"), folderId = null)
        tags.replaceTagNames(LibraryItemKind.Persona, rowan, listOf("Traveler"))
        val group = assertIs<FolderCreateResult.Created>(
          folders.create(LibraryItemKind.Persona, "Main Cast", parentId = null),
        ).folder
        folders.moveItem(LibraryItemKind.Persona, rowan, group.id)
      }

      openLibraryKind(library, LibraryKind.Personas)
      waitForText("Lira")

      openTagsPicker()
      onNodeWithText(plural(Res.plurals.filter_by_tags_show_personas, 2)).assertIsDisplayed()
      onNodeWithText(plural(Res.plurals.filter_by_tags_show_personas, 2)).performClick()
      waitForTagsChip(Res.string.details_collapsed)

      waitForText("Main Cast")
      onAllNodes(hasText("Main Cast") and hasClickAction()).onFirst().performClick()
      waitForText("Rowan")

      openTagsPicker()
      onNodeWithText(plural(Res.plurals.filter_by_tags_show_personas, 1)).assertIsDisplayed()
    }
  }

  @Test
  fun lorebooksTagsSheetCountsVisibleListWithNoTagTicked() = runComposeUiTest {
    LiveLibrary.use { library ->
      runBlocking {
        val lorebooks = library.koin.get<LorebookRepository>()
        val tags = library.koin.get<TagRepository>()
        val folders = library.koin.get<FolderRepository>()
        val ids = library.koin.get<IdFactory>()
        val harbour = Lorebook(id = ids.newId(), name = "Harbour", global = false, entries = emptyList())
        val citadel = Lorebook(id = ids.newId(), name = "Citadel", global = false, entries = emptyList())
        assertIs<LorebookSaveResult.Saved>(lorebooks.create(harbour, folderId = null))
        assertIs<LorebookSaveResult.Saved>(lorebooks.create(citadel, folderId = null))
        tags.replaceTagNames(LibraryItemKind.Lorebook, harbour.id, listOf("Sea"))
        val world = assertIs<FolderCreateResult.Created>(
          folders.create(LibraryItemKind.Lorebook, "Coast", parentId = null),
        ).folder
        folders.moveItem(LibraryItemKind.Lorebook, harbour.id, world.id)
      }

      openLibraryKind(library, LibraryKind.Lorebooks)
      waitForText("Citadel")

      openTagsPicker()
      onNodeWithText(plural(Res.plurals.filter_by_tags_show_lorebooks, 1)).assertIsDisplayed()
      onNodeWithText(plural(Res.plurals.filter_by_tags_show_lorebooks, 1)).performClick()
      waitForTagsChip(Res.string.details_collapsed)

      waitForText("Coast")
      onAllNodes(hasText("Coast") and hasClickAction()).onFirst().performClick()
      waitForText("Harbour")

      openTagsPicker()
      onNodeWithText(plural(Res.plurals.filter_by_tags_show_lorebooks, 1)).assertIsDisplayed()
    }
  }
}
