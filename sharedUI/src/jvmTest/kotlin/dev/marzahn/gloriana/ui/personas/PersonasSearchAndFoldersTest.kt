package dev.marzahn.gloriana.ui.personas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.AttachChanges
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.components.SEARCH_FIELD_TEST_TAG
import dev.marzahn.gloriana.ui.lists.FAVOURITE_ROW_MARK_TEST_TAG
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.favourite
import dev.marzahn.gloriana.ui.resources.filter_by_tags_show_personas
import dev.marzahn.gloriana.ui.resources.filter_by_tags_title
import dev.marzahn.gloriana.ui.resources.filter_clear
import dev.marzahn.gloriana.ui.resources.filter_favourites
import dev.marzahn.gloriana.ui.resources.filter_has_lorebook
import dev.marzahn.gloriana.ui.resources.filter_tags
import dev.marzahn.gloriana.ui.resources.folder_all_personas
import dev.marzahn.gloriana.ui.resources.folder_delete_action
import dev.marzahn.gloriana.ui.resources.folder_delete_title
import dev.marzahn.gloriana.ui.resources.folder_make
import dev.marzahn.gloriana.ui.resources.folder_more_for
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.folder_new
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.search_everywhere
import dev.marzahn.gloriana.ui.resources.search_no_match_personas_text_filters
import dev.marzahn.gloriana.ui.resources.sort_last_chatted
import dev.marzahn.gloriana.ui.resources.sort_name
import dev.marzahn.gloriana.ui.resources.sort_newest_first
import dev.marzahn.gloriana.ui.resources.sort_your_order
import dev.marzahn.gloriana.ui.resources.tags_field_placeholder
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
class PersonasSearchAndFoldersTest {
  private fun ComposeUiTest.showPersonasWorkbench(library: LiveLibrary) {
    setContent {
      library.Show {
        Box(Modifier.size(1000.dp, 760.dp)) {
          val navigator = rememberShellNavigator(Destination.Library)
          LaunchedEffect(navigator) { navigator.showLibraryKind(LibraryKind.Personas) }
          GlorianaApp(
            navigator = navigator,
            entryProvider = koinEntryProvider(),
            escapeKey = EscapeKey(),
          )
        }
      }
    }
  }

  private fun ComposeUiTest.waitUntilShown(text: String) {
    waitUntil(timeoutMillis = WAIT_MS) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitUntilGone(text: String) {
    waitUntil(timeoutMillis = WAIT_MS) { onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
  }

  private fun ComposeUiTest.rowTop(name: String): Float =
    onAllNodes(hasText(name) and hasClickAction()).onFirst().fetchSemanticsNode().boundsInRoot.top

  private fun ComposeUiTest.waitUntilOrder(first: String, second: String) {
    waitUntil(timeoutMillis = WAIT_MS) {
      val firstNodes = onAllNodes(hasText(first) and hasClickAction()).fetchSemanticsNodes()
      val secondNodes = onAllNodes(hasText(second) and hasClickAction()).fetchSemanticsNodes()
      firstNodes.isNotEmpty() && secondNodes.isNotEmpty() &&
        firstNodes.first().boundsInRoot.top < secondNodes.first().boundsInRoot.top
    }
  }

  private suspend fun LiveLibrary.savePersona(
    name: String,
    description: String = "",
    tags: List<String> = emptyList(),
    lorebookIds: Set<Uuid> = emptySet(),
    folderId: Uuid? = null,
  ): Uuid {
    val id = koin.get<IdFactory>().newId()
    koin.get<PersonaRepository>().create(
      id = id,
      fields = PersonaFields(name = name, description = description),
      folderId = folderId,
      lorebooks = AttachChanges(attached = lorebookIds),
      tags = tags,
    )
    return id
  }

  @Test
  fun cuj7Step1And4_nestedFoldersMoveViaMenuAndBrowseShowDirectContents() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking { library.savePersona("Wren") }
      runBlocking { library.savePersona("Rowan") }
      val folders = library.koin.get<FolderRepository>()

      showPersonasWorkbench(library)
      waitUntilShown("Wren")

      onNodeWithContentDescription(getString(Res.string.folder_new), useUnmergedTree = true).performClick()
      onNode(hasSetTextAction() and isFocused()).performTextInput("Campaigns")
      onNodeWithText(getString(Res.string.folder_make)).performClick()
      waitUntilShown("Campaigns")

      onNodeWithText("Campaigns").performClick()
      waitUntilGone("Wren")

      onNodeWithContentDescription(getString(Res.string.folder_new), useUnmergedTree = true).performClick()
      onNode(hasSetTextAction() and isFocused()).performTextInput("Fantasy")
      onNodeWithText(getString(Res.string.folder_make)).performClick()
      waitUntilShown("Fantasy")

      onNodeWithText(getString(Res.string.folder_all_personas)).performClick()
      waitUntilShown("Wren")

      onNodeWithContentDescription(getString(Res.string.more_for, "Wren")).performClick()
      onNodeWithText(getString(Res.string.folder_move_to)).performClick()
      waitUntilShown("Fantasy")
      onNodeWithText("Fantasy").performClick()
      waitUntilGone("Wren")

      onNodeWithText("Campaigns").performClick()
      waitUntilShown("Fantasy")
      onNodeWithText("Wren").assertDoesNotExist()

      onNodeWithText("Fantasy").performClick()
      waitUntilShown("Wren")
      onNodeWithText("Rowan").assertDoesNotExist()
      assertEquals(0, runBlocking { folders.folders(LibraryItemKind.Character).first().size })
      assertEquals(0, runBlocking { folders.folders(LibraryItemKind.Lorebook).first().size })
    }
  }

  @Test
  fun cuj7Step2_personaPageEditsTagsAndSharesCaseInsensitiveTag() = LiveLibrary.use { library ->
    runComposeUiTest {
      val wrenId = runBlocking { library.savePersona("Wren") }
      val tagRepo = library.koin.get<TagRepository>()
      runBlocking { tagRepo.findOrCreate("Hero") }

      showPersonasWorkbench(library)
      waitUntilShown("Wren")
      onNodeWithText("Wren").performClick()

      val tagPlaceholder = getString(Res.string.tags_field_placeholder)
      waitUntilShown(tagPlaceholder)
      onNode(hasText(tagPlaceholder) and hasSetTextAction()).performScrollTo().performClick()
      onNode(hasSetTextAction() and isFocused()).performTextInput("hero")
      onNode(hasSetTextAction() and isFocused()).performImeAction()
      onNode(hasSetTextAction() and isFocused()).performTextInput("Archivist")
      onNode(hasSetTextAction() and isFocused()).performImeAction()

      onNodeWithText(getString(Res.string.save)).performScrollTo().performClick()
      waitUntil(timeoutMillis = WAIT_MS) {
        runBlocking { tagRepo.currentTagsOf(LibraryItemKind.Persona, wrenId).map { it.name }.toSet() } ==
          setOf("Hero", "Archivist")
      }
      val allTags = runBlocking { tagRepo.tags().first().map { it.name } }
      assertEquals(1, allTags.count { it.equals("hero", ignoreCase = true) })
    }
  }

  @Test
  fun cuj7Step3_favouriteOnPersonaPageShowsMarkInList() = LiveLibrary.use { library ->
    runComposeUiTest {
      val wrenId = runBlocking { library.savePersona("Wren") }
      val favourites = library.koin.get<FavouriteRepository>()

      showPersonasWorkbench(library)
      waitUntilShown("Wren")
      onNodeWithTag(FAVOURITE_ROW_MARK_TEST_TAG, useUnmergedTree = true).assertDoesNotExist()
      onNodeWithText("Wren").performClick()

      val favLabel = getString(Res.string.favourite)
      waitUntil(timeoutMillis = WAIT_MS) {
        onAllNodes(hasContentDescription(favLabel)).fetchSemanticsNodes().isNotEmpty()
      }
      onNodeWithContentDescription(favLabel).performClick()

      waitUntil(timeoutMillis = WAIT_MS) {
        runBlocking { favourites.isFavourite(FavouriteKind.Persona, wrenId).first() }
      }
      waitUntil(timeoutMillis = WAIT_MS) {
        val mark = onNodeWithTag(FAVOURITE_ROW_MARK_TEST_TAG, useUnmergedTree = true)
        onAllNodes(hasContentDescription(favLabel)).fetchSemanticsNodes().isNotEmpty() &&
          mark.fetchSemanticsNode().boundsInRoot.width > 0f
      }
      onNodeWithTag(FAVOURITE_ROW_MARK_TEST_TAG, useUnmergedTree = true).assertIsDisplayed()
    }
  }

  @Test
  fun cuj7Step5_searchAndFolderScopeOnPersonas() = LiveLibrary.use { library ->
    runComposeUiTest {
      val folders = library.koin.get<FolderRepository>()
      val seaFolder = assertIs<FolderCreateResult.Created>(
        runBlocking { folders.create(LibraryItemKind.Persona, "Sea") },
      ).folder
      runBlocking {
        library.savePersona(name = "Captain Wren", description = "Sails the northern sea", folderId = seaFolder.id)
        library.savePersona(name = "Scribe Rowan", description = "Maps the northern archive")
      }

      showPersonasWorkbench(library)
      waitUntilShown("Sea")

      val searchField = onNodeWithTag(SEARCH_FIELD_TEST_TAG)
      searchField.performTextInput("northern")
      waitUntilShown("Captain Wren")
      waitUntilShown("Scribe Rowan")
      searchField.performTextClearance()

      onNodeWithText("Sea").performClick()
      waitUntilShown("Captain Wren")
      onNodeWithText("Scribe Rowan").assertDoesNotExist()
      searchField.performTextInput("northern")
      waitUntilShown("Captain Wren")
      onNodeWithText("Scribe Rowan").assertDoesNotExist()
      searchField.performTextClearance()
      searchField.performTextInput("archive")
      waitUntilShown(getString(Res.string.search_everywhere))
      onNodeWithText(getString(Res.string.search_everywhere)).performClick()
      waitUntilShown("Scribe Rowan")
    }
  }

  @Test
  fun cuj7Step5_filtersAndNoMatchOnPersonas() = LiveLibrary.use { library ->
    runComposeUiTest {
      val bookId = library.koin.get<IdFactory>().newId()
      val bookResult = runBlocking {
        library.koin.get<LorebookRepository>().create(
          Lorebook(bookId, "Harbor Lore", global = false, emptyList()),
          folderId = null,
        )
      }
      assertIs<LorebookSaveResult.Saved>(bookResult)
      val alphaId = runBlocking {
        library.savePersona(
          name = "Captain Wren",
          tags = listOf("Nautical"),
          lorebookIds = setOf(bookId),
        )
      }
      runBlocking {
        library.savePersona(name = "Scribe Rowan", tags = listOf("Nautical", "Scholar"))
        library.koin.get<FavouriteRepository>().setFavourite(FavouriteKind.Persona, alphaId, true)
      }

      showPersonasWorkbench(library)
      waitUntilShown("Captain Wren")

      onNodeWithText(getString(Res.string.filter_favourites)).performClick()
      waitUntilGone("Scribe Rowan")
      onNodeWithText("Captain Wren").assertIsDisplayed()

      onNodeWithText(getString(Res.string.filter_clear)).performScrollTo().performClick()
      waitUntilShown("Scribe Rowan")

      onNodeWithText(getString(Res.string.filter_has_lorebook)).performScrollTo().performClick()
      waitUntilGone("Scribe Rowan")
      onNodeWithText("Captain Wren").assertIsDisplayed()

      onNodeWithText(getString(Res.string.filter_clear)).performScrollTo().performClick()
      waitUntilShown("Scribe Rowan")

      onNodeWithText(getString(Res.string.filter_tags)).performScrollTo().performClick()
      waitUntilShown(getString(Res.string.filter_by_tags_title))
      onNodeWithText("Nautical").performClick()
      onNodeWithText("Scholar").performClick()
      onNodeWithText("Scholar").performClick()
      onNodeWithText(getPluralString(Res.plurals.filter_by_tags_show_personas, 1, 1)).performClick()
      waitUntilGone("Scribe Rowan")
      onNodeWithText("Captain Wren").assertIsDisplayed()

      onNodeWithTag(SEARCH_FIELD_TEST_TAG).performTextInput("zzzzz")
      waitUntilShown(getString(Res.string.search_no_match_personas_text_filters, "zzzzz"))
      onAllNodesWithText(getString(Res.string.filter_clear)).onFirst().performScrollTo().assertIsDisplayed()
    }
  }

  @Test
  fun cuj7Step6_sortsOrderPersonaRowsCorrectly() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking {
        library.savePersona("Alba")
        delay(10)
        val zaraId = library.savePersona("Zara")
        delay(10)
        library.savePersona("Milo")
        val charId = library.importedCharacter("Ada")
        val chats = library.koin.get<ChatRepository>()
        val defaults = chats.newChatDefaults()
        val started = chats.start(
          NewChat(
            characterId = charId,
            personaId = zaraId,
            presetId = checkNotNull(defaults.presetId),
            connectionId = defaults.connectionId,
          ),
        )
        assertIs<StartChatResult.Started>(started)
      }

      showPersonasWorkbench(library)
      waitUntilShown("Milo")

      waitUntilOrder("Alba", "Zara")
      waitUntilOrder("Zara", "Milo")

      onNodeWithText(getString(Res.string.sort_your_order)).performScrollTo().performClick()
      onNodeWithText(getString(Res.string.sort_name)).performClick()
      waitUntilOrder("Alba", "Milo")
      waitUntilOrder("Milo", "Zara")

      onNodeWithText(getString(Res.string.sort_name)).performScrollTo().performClick()
      onNodeWithText(getString(Res.string.sort_newest_first)).performClick()
      waitUntilOrder("Milo", "Zara")
      waitUntilOrder("Zara", "Alba")

      onNodeWithText(getString(Res.string.sort_newest_first)).performScrollTo().performClick()
      onNodeWithText(getString(Res.string.sort_last_chatted)).performClick()
      waitUntilOrder("Zara", "Alba")
      assertTrue(rowTop("Zara") < rowTop("Alba"))
      assertTrue(rowTop("Alba") < rowTop("Milo"))
    }
  }

  @Test
  fun folderDeleteConfirmationMovesPersonasAndSubfoldersUp() = LiveLibrary.use { library ->
    runComposeUiTest {
      val folders = library.koin.get<FolderRepository>()
      val parent = assertIs<FolderCreateResult.Created>(
        runBlocking { folders.create(LibraryItemKind.Persona, "Archive") },
      ).folder
      val child = assertIs<FolderCreateResult.Created>(
        runBlocking { folders.create(LibraryItemKind.Persona, "Nested", parentId = parent.id) },
      ).folder
      val personaId = runBlocking { library.savePersona("Wren", folderId = parent.id) }

      showPersonasWorkbench(library)
      waitUntilShown("Archive")

      onNodeWithContentDescription(getString(Res.string.folder_more_for, "Archive")).performClick()
      onNodeWithText(getString(Res.string.delete)).performClick()
      waitUntilShown(getString(Res.string.folder_delete_title, "Archive"))
      onNodeWithText(getString(Res.string.folder_delete_action)).performClick()

      waitUntilShown("Wren")
      waitUntilShown("Nested")
      assertEquals(null, runBlocking { folders.folderOf(LibraryItemKind.Persona, personaId).first() })
      assertTrue(runBlocking { folders.folder(child.id).first()?.parentId == null })
    }
  }
}
