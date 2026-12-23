package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterSaves
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.AttachChanges
import dev.marzahn.gloriana.logic.lorebook.CharacterLorebookChanges
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_chats
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.favourite
import dev.marzahn.gloriana.ui.resources.filter_by_tags_title
import dev.marzahn.gloriana.ui.resources.filter_clear
import dev.marzahn.gloriana.ui.resources.filter_favourites
import dev.marzahn.gloriana.ui.resources.filter_has_lorebook
import dev.marzahn.gloriana.ui.resources.filter_tags
import dev.marzahn.gloriana.ui.resources.folder_delete_action
import dev.marzahn.gloriana.ui.resources.folder_delete_rename_line
import dev.marzahn.gloriana.ui.resources.folder_delete_title
import dev.marzahn.gloriana.ui.resources.folder_make
import dev.marzahn.gloriana.ui.resources.folder_more_for
import dev.marzahn.gloriana.ui.resources.folder_new
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.search_count_characters
import dev.marzahn.gloriana.ui.resources.search_failed_headline
import dev.marzahn.gloriana.ui.resources.search_no_match_text_filters
import dev.marzahn.gloriana.ui.resources.sort_name
import dev.marzahn.gloriana.ui.resources.sort_newest_first
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.tapDestination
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
@HeavyUi
class CharactersLibrarySearchAndFoldersTest {
  private fun ComposeUiTest.showWorkbench(library: LiveLibrary) {
    setContent {
      library.Show {
        Box(Modifier.size(1000.dp, 760.dp)) {
          GlorianaApp(
            navigator = rememberShellNavigator(Destination.Library),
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

  private suspend fun LiveLibrary.saveCharacter(
    name: String,
    creator: String = "",
    description: String = "",
    creatorNotes: String = "",
    tagsText: String = "",
    lorebookIds: Set<Uuid> = emptySet(),
  ): Uuid {
    val id = koin.get<IdFactory>().newId()
    koin.get<CharacterSaves>().create(
      id,
      CharacterDraft(
        fields = CharacterFields(
          name = name,
          creator = creator,
          description = description,
          creatorNotes = creatorNotes,
        ),
        tagsText = tagsText,
      ),
      CharacterLorebookChanges(AttachChanges(attached = lorebookIds)),
    )
    return id
  }

  @Test
  fun cuj7Step1And4_nestedFoldersMoveAndBrowseShowDirectContents() = LiveLibrary.use { library ->
    runComposeUiTest {
      val adaId = runBlocking { library.saveCharacter("Ada") }
      val boId = runBlocking { library.saveCharacter("Bo") }
      val folders = library.koin.get<FolderRepository>()

      showWorkbench(library)
      waitUntilShown("Ada")

      onNodeWithContentDescription(getString(Res.string.folder_new), useUnmergedTree = true).performClick()
      onNode(hasSetTextAction() and isFocused()).performTextInput("Stories")
      onNodeWithText(getString(Res.string.folder_make)).performClick()
      waitUntilShown("Stories")

      onNodeWithText("Stories").performClick()
      waitUntilGone("Ada")

      onNodeWithContentDescription(getString(Res.string.folder_new), useUnmergedTree = true).performClick()
      onNode(hasSetTextAction() and isFocused()).performTextInput("Fantasy")
      onNodeWithText(getString(Res.string.folder_make)).performClick()
      waitUntilShown("Fantasy")

      runBlocking {
        val fantasy = folders.folders(LibraryItemKind.Character).first().first { it.name == "Fantasy" }
        folders.moveItem(LibraryItemKind.Character, adaId, fantasy.id)
      }

      onNodeWithText("Fantasy").performClick()
      waitUntilShown("Ada")
      onNodeWithText("Bo").assertDoesNotExist()
      assertEquals(0, runBlocking { folders.folders(LibraryItemKind.Persona).first().size })
      assertEquals(0, runBlocking { folders.folders(LibraryItemKind.Lorebook).first().size })
      assertEquals(boId, boId)
    }
  }

  @Test
  fun cuj7Step3_favouriteOnCharacterPageShowsMarkInGrid() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking { library.saveCharacter("Ada") }
      showWorkbench(library)
      waitUntilShown("Ada")

      onNodeWithText("Ada").performClick()
      val favLabel = getString(Res.string.favourite)
      waitUntil(timeoutMillis = WAIT_MS) {
        onAllNodes(hasContentDescription(favLabel)).fetchSemanticsNodes().isNotEmpty()
      }
      onNodeWithContentDescription(favLabel).performClick()

      waitUntil(timeoutMillis = WAIT_MS) {
        onAllNodes(hasContentDescription("Ada, $favLabel")).fetchSemanticsNodes().isNotEmpty()
      }
      onNodeWithContentDescription("Ada, $favLabel").assertIsDisplayed()
    }
  }

  @Test
  fun cuj7Step5_searchMatchesNameCreatorTagDescriptionAndCreatorNotes() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking {
        library.saveCharacter(
          name = "Captain Oren",
          creator = "WrenMaker",
          description = "Sails the northern tempest.",
          creatorNotes = "Built for maritime quests.",
          tagsText = "seafarer",
        )
        library.saveCharacter(
          name = "Lyra Vance",
          creator = "OtherAuthor",
          description = "A quiet clockmaker.",
          creatorNotes = "Steampunk setting.",
          tagsText = "clockwork",
        )
      }
      showWorkbench(library)
      waitUntilShown("Captain Oren")
      waitUntilShown("Lyra Vance")

      val searchField = onAllNodes(hasSetTextAction()).onFirst()
      for (query in listOf("Oren", "WrenMaker", "seafarer", "tempest", "maritime")) {
        searchField.performTextClearance()
        searchField.performTextInput(query)
        waitUntil(timeoutMillis = WAIT_MS) {
          onAllNodesWithText("Captain Oren").fetchSemanticsNodes().isNotEmpty() &&
            onAllNodesWithText("Lyra Vance").fetchSemanticsNodes().isEmpty()
        }
        onNodeWithText("Captain Oren").assertIsDisplayed()
      }
    }
  }

  @Test
  fun aSearchThatCantBeReadSaysSoAndRetryFindsAndCountsTheTiles() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking { library.saveCharacter("Captain Oren") }
      showWorkbench(library)
      waitUntilShown("Captain Oren")

      library.hideColumnsOf("characters_fts")
      onAllNodes(hasSetTextAction()).onFirst().performTextInput("Oren")
      waitUntilShown(getString(Res.string.search_failed_headline))

      library.showColumnsAgain("characters_fts")
      onNodeWithText(getString(Res.string.retry)).performClick()
      waitUntilShown("Captain Oren")
      waitUntilShown(getPluralString(Res.plurals.search_count_characters, 1, 1))
    }
  }

  @Test
  fun cuj7Step6_filtersIncludeExcludeTagsFolderFavouritesLorebookAndSorts() = LiveLibrary.use { library ->
    runComposeUiTest {
      val folders = library.koin.get<FolderRepository>()
      val favourites = library.koin.get<FavouriteRepository>()
      val lorebooks = library.koin.get<LorebookRepository>()
      val ids = library.koin.get<IdFactory>()

      runBlocking {
        val stories = assertIs<FolderCreateResult.Created>(
          folders.create(LibraryItemKind.Character, "Stories"),
        ).folder
        val bookId = ids.newId()
        assertIs<LorebookSaveResult.Saved>(
          lorebooks.create(
            Lorebook(bookId, name = "World Atlas", global = false, entries = emptyList()),
            folderId = null,
          ),
        )
        val zed = library.saveCharacter("Zed", tagsText = "fantasy, dark")
        val alice = library.saveCharacter("Alice", tagsText = "fantasy, cozy", lorebookIds = setOf(bookId))
        val bob = library.saveCharacter("Bob", tagsText = "scifi")

        folders.moveItem(LibraryItemKind.Character, zed, stories.id)
        folders.moveItem(LibraryItemKind.Character, alice, stories.id)
        favourites.setFavourite(FavouriteKind.Character, alice, true)
        assertEquals(bob, bob)
      }

      showWorkbench(library)
      waitUntilShown("Stories")
      waitUntilShown("Bob")

      onNodeWithText("Stories").performClick()
      waitUntilShown("Alice")
      waitUntilShown("Zed")
      onNodeWithText("Bob").assertDoesNotExist()

      onNodeWithText(getString(Res.string.filter_tags)).performScrollTo().performClick()
      waitUntilShown(getString(Res.string.filter_by_tags_title))
      onNodeWithText("fantasy").performClick()
      onNodeWithText("dark").performClick()
      onNodeWithText("dark").performClick()
      onNodeWithText("Show 1 Character").performClick()

      waitUntilGone("Zed")
      onNodeWithText("Alice").assertIsDisplayed()

      onNodeWithText(getString(Res.string.filter_favourites)).performScrollTo().performClick()
      onNodeWithText(getString(Res.string.filter_has_lorebook)).performScrollTo().performClick()
      onNodeWithText("Alice").assertIsDisplayed()

      onNodeWithText(getString(Res.string.filter_clear)).performScrollTo().performClick()
      waitUntilShown("Zed")

      onNodeWithText(getString(Res.string.sort_newest_first)).performScrollTo().performClick()
      onNodeWithText(getString(Res.string.sort_name)).performClick()
      waitUntilShown("Alice")
      val aliceX = onNodeWithText("Alice").fetchSemanticsNode().positionInRoot.x
      val zedX = onNodeWithText("Zed").fetchSemanticsNode().positionInRoot.x
      assertTrue(aliceX < zedX)
    }
  }

  @Test
  fun noMatchStateKeepsFiltersAndSearchText() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking { library.saveCharacter("Ada") }
      showWorkbench(library)
      waitUntilShown("Ada")

      onNodeWithText(getString(Res.string.filter_favourites)).performScrollTo().performClick()
      onAllNodes(hasSetTextAction()).onFirst().performTextInput("zzzznohit")

      val expectedNoMatch = getString(Res.string.search_no_match_text_filters, "zzzznohit")
      waitUntilShown(expectedNoMatch)
      onNodeWithText(expectedNoMatch).assertIsDisplayed()
      onNodeWithText(getString(Res.string.filter_favourites)).assertIsSelected()
      onNode(hasText("zzzznohit")).assertExists()
    }
  }

  @Test
  fun deleteFolderConfirmationShowsSubFolderRenameAndDeletes() = LiveLibrary.use { library ->
    runComposeUiTest {
      val folders = library.koin.get<FolderRepository>()
      runBlocking {
        library.saveCharacter("Ada")
        assertIs<FolderCreateResult.Created>(folders.create(LibraryItemKind.Character, "Fantasy"))
        val stories = assertIs<FolderCreateResult.Created>(
          folders.create(LibraryItemKind.Character, "Stories"),
        ).folder
        assertIs<FolderCreateResult.Created>(folders.create(LibraryItemKind.Character, "Fantasy", stories.id))
      }

      showWorkbench(library)
      waitUntilShown("Stories")
      onNodeWithText("Stories").performClick()
      waitUntilShown("Fantasy")

      onNodeWithContentDescription(getString(Res.string.folder_more_for, "Stories")).performClick()
      onNodeWithText("Delete").performClick()

      val title = getString(Res.string.folder_delete_title, "Stories")
      val renameLine = getString(Res.string.folder_delete_rename_line, "Fantasy", "Fantasy (2)")
      waitUntilShown(title)
      onNodeWithText(renameLine).assertIsDisplayed()

      onNodeWithText(getString(Res.string.folder_delete_action)).performClick()
      waitUntilShown("Fantasy (2)")
      onNodeWithText("Fantasy (2)").assertIsDisplayed()
    }
  }

  @Test
  fun onceTheLibraryTabWasTappedAgainAFolderAndSearchOpenedLaterStillOutlastAVisitElsewhere() =
    LiveLibrary.use { library ->
      runComposeUiTest {
        runBlocking {
          val folders = library.koin.get<FolderRepository>()
          val stories = folders.create(LibraryItemKind.Character, "Stories")
          val ada = library.saveCharacter("Ada")
          folders.moveItem(LibraryItemKind.Character, ada, assertIs<FolderCreateResult.Created>(stories).folder.id)
          library.saveCharacter("Adam")
        }
        showWorkbench(library)
        waitUntilShown("Adam")
        tapDestination(Res.string.destination_library)
        waitForIdle()

        onNodeWithText("Stories").performClick()
        waitUntilGone("Adam")
        onAllNodes(hasSetTextAction()).onFirst().performTextInput("Ad")
        waitUntilShown(getPluralString(Res.plurals.search_count_characters, 1, 1))
        tapDestination(Res.string.destination_chats)
        waitUntilGone("Ada")
        tapDestination(Res.string.destination_library)
        waitUntilShown("Ada")
        waitForIdle()

        onNode(hasSetTextAction() and hasText("Ad")).assertIsDisplayed()
        onNodeWithText("Adam").assertDoesNotExist()

        tapDestination(Res.string.destination_library)
        waitUntilShown("Adam")
        onNode(hasSetTextAction() and hasText("Ad")).assertDoesNotExist()
      }
    }

  @Test
  fun aScrolledSearchIsWhereItWasLeftAfterAVisitToAnotherTab() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking { repeat(40) { library.saveCharacter("Keeper ${it + 10}") } }
      showWorkbench(library)
      waitUntilShown("Keeper 49")
      onAllNodes(hasSetTextAction()).onFirst().performTextInput("Keeper")
      waitUntilShown(getPluralString(Res.plurals.search_count_characters, 40, 40))
      onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText("Keeper ", substring = true)))
        .performScrollToNode(hasText("Keeper 20"))
      onNodeWithText("Keeper 20").assertIsDisplayed()

      tapDestination(Res.string.destination_chats)
      waitUntilGone("Keeper 20")
      tapDestination(Res.string.destination_library)
      waitUntilShown("Keeper")

      onNodeWithText("Keeper 20").assertIsDisplayed()
    }
  }

  @Test
  fun retryAfterASearchThatDidNotRunShowsItsResultsAndCount() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking { library.saveCharacter("Keeper") }
      showWorkbench(library)
      waitUntilShown("Keeper")
      library.makeUnreadable("characters_fts")
      RecordedFallbacks().use { fallbacks ->
        onAllNodes(hasSetTextAction()).onFirst().performTextInput("Keep")
        waitUntilShown(getString(Res.string.search_failed_headline))
        waitUntil("the results and the count each leave a cause") {
          fallbacks.entries.count { "SQLiteException" in it } == 2
        }
      }
      library.makeReadableAgain("characters_fts")

      tap(hasText(getString(Res.string.retry)))

      waitUntilShown("Keeper")
      waitUntilShown(getPluralString(Res.plurals.search_count_characters, 1, 1))
      onNodeWithText(getString(Res.string.search_failed_headline), substring = true).assertDoesNotExist()
    }
  }
}
