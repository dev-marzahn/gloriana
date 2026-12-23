package dev.marzahn.gloriana.ui.lorebooks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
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
import dev.marzahn.gloriana.logic.lorebook.AttachResult
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.search.DEFAULT_SEARCH_PAGE_SIZE
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.components.SEARCH_FIELD_TEST_TAG
import dev.marzahn.gloriana.ui.lists.FAVOURITE_ROW_MARK_TEST_TAG
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.destination_chats
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.favourite
import dev.marzahn.gloriana.ui.resources.filter_by_tags_show_lorebooks
import dev.marzahn.gloriana.ui.resources.filter_by_tags_title
import dev.marzahn.gloriana.ui.resources.filter_clear
import dev.marzahn.gloriana.ui.resources.filter_favourites
import dev.marzahn.gloriana.ui.resources.filter_has_lorebook
import dev.marzahn.gloriana.ui.resources.filter_tags
import dev.marzahn.gloriana.ui.resources.folder_all_lorebooks
import dev.marzahn.gloriana.ui.resources.folder_delete_action
import dev.marzahn.gloriana.ui.resources.folder_delete_title
import dev.marzahn.gloriana.ui.resources.folder_make
import dev.marzahn.gloriana.ui.resources.folder_more_for
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.folder_new
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.search_count_lorebooks
import dev.marzahn.gloriana.ui.resources.search_everywhere
import dev.marzahn.gloriana.ui.resources.search_failed_headline
import dev.marzahn.gloriana.ui.resources.search_no_match_lorebooks_text_filters
import dev.marzahn.gloriana.ui.resources.sort_last_chatted
import dev.marzahn.gloriana.ui.resources.sort_name
import dev.marzahn.gloriana.ui.resources.sort_newest_first
import dev.marzahn.gloriana.ui.resources.tags_field_placeholder
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.awaitGone
import dev.marzahn.gloriana.ui.testing.awaitNode
import dev.marzahn.gloriana.ui.testing.awaitOnFrames
import dev.marzahn.gloriana.ui.testing.awaitSignal
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.testing.waitFor
import dev.marzahn.gloriana.ui.testing.withManualClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class LorebooksSearchAndFoldersTest {
  private fun ComposeUiTest.showLorebooksWorkbench(library: LiveLibrary) {
    setContent {
      library.Show {
        Box(Modifier.size(1000.dp, 760.dp)) {
          val navigator = rememberShellNavigator(Destination.Library)
          LaunchedEffect(navigator) { navigator.showLibraryKind(LibraryKind.Lorebooks) }
          GlorianaApp(
            navigator = navigator,
            entryProvider = koinEntryProvider(),
            escapeKey = EscapeKey(),
          )
        }
      }
    }
  }

  private fun ComposeUiTest.waitUntilShown(text: String) = awaitNode(hasText(text, substring = true))

  private fun ComposeUiTest.waitUntilGone(text: String) = awaitGone(hasText(text))

  private fun ComposeUiTest.rowTop(name: String): Float =
    onAllNodes(hasText(name) and hasClickAction()).onFirst().fetchSemanticsNode().boundsInRoot.top

  private fun ComposeUiTest.waitUntilOrder(first: String, second: String) {
    awaitOnFrames("$first above $second") {
      val firstNodes = onAllNodes(hasText(first) and hasClickAction()).fetchSemanticsNodes()
      val secondNodes = onAllNodes(hasText(second) and hasClickAction()).fetchSemanticsNodes()
      firstNodes.isNotEmpty() && secondNodes.isNotEmpty() &&
        firstNodes.first().boundsInRoot.top < secondNodes.first().boundsInRoot.top
    }
  }

  private suspend fun LiveLibrary.saveLorebook(
    name: String,
    tags: List<String> = emptyList(),
    folderId: Uuid? = null,
  ): Uuid {
    val id = koin.get<IdFactory>().newId()
    val result = koin.get<LorebookRepository>().create(
      lorebook = Lorebook(id = id, name = name, global = false, entries = emptyList()),
      folderId = folderId,
      tags = tags,
    )
    assertIs<LorebookSaveResult.Saved>(result)
    return id
  }

  @Test
  fun cuj7Step1And4_nestedFoldersMoveViaMenuAndBrowseShowDirectContents() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking { library.saveLorebook("Old Harbor") }
      runBlocking { library.saveLorebook("Iron Spire") }
      val folders = library.koin.get<FolderRepository>()

      showLorebooksWorkbench(library)
      waitUntilShown("Old Harbor")

      onNodeWithContentDescription(getString(Res.string.folder_new), useUnmergedTree = true).performClick()
      onNode(hasSetTextAction() and isFocused()).performTextInput("Worlds")
      onNodeWithText(getString(Res.string.folder_make)).performClick()
      waitUntilShown("Worlds")

      onNodeWithText("Worlds").performClick()
      waitUntilGone("Old Harbor")

      onNodeWithContentDescription(getString(Res.string.folder_new), useUnmergedTree = true).performClick()
      onNode(hasSetTextAction() and isFocused()).performTextInput("Maritime")
      onNodeWithText(getString(Res.string.folder_make)).performClick()
      waitUntilShown("Maritime")

      onNodeWithText(getString(Res.string.folder_all_lorebooks)).performClick()
      waitUntilShown("Old Harbor")

      onNodeWithContentDescription(getString(Res.string.more_for, "Old Harbor")).performClick()
      onNodeWithText(getString(Res.string.folder_move_to)).performClick()
      waitUntilShown("Maritime")
      onNodeWithText("Maritime").performClick()
      waitUntilGone("Old Harbor")

      onNodeWithText("Worlds").performClick()
      waitUntilShown("Maritime")
      onNodeWithText("Old Harbor").assertDoesNotExist()

      onNodeWithText("Maritime").performClick()
      waitUntilShown("Old Harbor")
      onNodeWithText("Iron Spire").assertDoesNotExist()
      assertEquals(0, runBlocking { folders.folders(LibraryItemKind.Character).first().size })
      assertEquals(0, runBlocking { folders.folders(LibraryItemKind.Persona).first().size })
    }
  }

  @Test
  fun cuj7Step2_lorebookPageEditsTagsAndSharesCaseInsensitiveTag() = LiveLibrary.use { library ->
    runComposeUiTest {
      val harborId = runBlocking { library.saveLorebook("Old Harbor") }
      val tagRepo = library.koin.get<TagRepository>()
      runBlocking { tagRepo.findOrCreate("Maritime") }

      showLorebooksWorkbench(library)
      waitUntilShown("Old Harbor")
      onNodeWithText("Old Harbor").performClick()

      val tagPlaceholder = getString(Res.string.tags_field_placeholder)
      waitUntilShown(tagPlaceholder)
      onNode(hasText(tagPlaceholder) and hasSetTextAction()).performScrollTo().performClick()
      onNode(hasSetTextAction() and isFocused()).performTextInput("maritime")
      onNode(hasSetTextAction() and isFocused()).performImeAction()
      onNode(hasSetTextAction() and isFocused()).performTextInput("Worldbuilding")
      onNode(hasSetTextAction() and isFocused()).performImeAction()

      onNodeWithText(getString(Res.string.save)).performScrollTo().performClick()
      val tags = tagRepo.tagsOf(LibraryItemKind.Lorebook, harborId)
      awaitSignal("Maritime and Worldbuilding saved on Old Harbor", { tags.first() }) { saved ->
        saved.map { it.name }.toSet() == setOf("Maritime", "Worldbuilding")
      }
      val allTags = runBlocking { tagRepo.tags().first().map { it.name } }
      assertEquals(1, allTags.count { it.equals("maritime", ignoreCase = true) })
    }
  }

  @Test
  fun cuj7Step3_favouriteOnLorebookPageShowsMarkInList() = LiveLibrary.use { library ->
    runComposeUiTest {
      val harborId = runBlocking { library.saveLorebook("Old Harbor") }
      val favourites = library.koin.get<FavouriteRepository>()

      showLorebooksWorkbench(library)
      waitUntilShown("Old Harbor")
      onNodeWithTag(FAVOURITE_ROW_MARK_TEST_TAG, useUnmergedTree = true).assertDoesNotExist()
      onNodeWithText("Old Harbor").performClick()

      val favLabel = getString(Res.string.favourite)
      awaitNode(hasContentDescription(favLabel))
      onNodeWithContentDescription(favLabel).performClick()

      val favourite = favourites.isFavourite(FavouriteKind.Lorebook, harborId)
      awaitSignal("Old Harbor saved as favourite", { favourite.first() }) { it }
      val marks = onAllNodesWithTag(FAVOURITE_ROW_MARK_TEST_TAG, useUnmergedTree = true)
      awaitOnFrames("Old Harbor favourite mark in the list") { marks.fetchSemanticsNodes().isNotEmpty() }
      onNodeWithTag(FAVOURITE_ROW_MARK_TEST_TAG, useUnmergedTree = true).assertIsDisplayed()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class, InternalCoroutinesApi::class)
  private fun runSearchTest(block: suspend ComposeUiTest.(LiveLibrary) -> Unit) {
    val clock = StandardTestDispatcher()
    val swingWithVirtualDebounce = object : CoroutineDispatcher(), Delay by clock {
      override fun isDispatchNeeded(context: CoroutineContext) = Dispatchers.Swing.immediate.isDispatchNeeded(context)
      override fun dispatch(context: CoroutineContext, block: Runnable) = Dispatchers.Swing.dispatch(context, block)
    }
    Dispatchers.setMain(swingWithVirtualDebounce)
    try {
      LiveLibrary.use { library ->
        runComposeUiTest(ComposeUiTestConfig(effectContext = clock)) { block(library) }
      }
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun cuj7Step5_searchFolderScopeAndFiltersOnLorebooks() {
    runSearchTest { library ->
      val folders = library.koin.get<FolderRepository>()
      val seaFolder = assertIs<FolderCreateResult.Created>(
        runBlocking { folders.create(LibraryItemKind.Lorebook, "Sea") },
      ).folder
      val harborId = runBlocking {
        library.saveLorebook("Old Harbor", tags = listOf("Nautical"), folderId = seaFolder.id)
      }
      runBlocking {
        library.saveLorebook("Iron Harbor", tags = listOf("Nautical", "Steampunk"))
        library.saveLorebook("Coral Reef", folderId = seaFolder.id)
      }
      runBlocking {
        library.koin.get<FavouriteRepository>().setFavourite(FavouriteKind.Lorebook, harborId, true)
      }

      showLorebooksWorkbench(library)
      waitUntilShown("Sea")
      onNodeWithText(getString(Res.string.filter_has_lorebook)).assertDoesNotExist()

      val searchField = onNodeWithTag(SEARCH_FIELD_TEST_TAG)
      searchField.performTextInput("Harbor")
      waitUntilShown("Old Harbor")
      waitUntilShown("Iron Harbor")
      searchField.performTextClearance()

      onNodeWithText("Sea").performClick()
      waitUntilShown("Coral Reef")
      waitUntilShown("Old Harbor")
      onNodeWithText("Iron Harbor").assertDoesNotExist()
      withManualClock {
        searchField.performTextInput("Harbor")
        waitUntilGone("Coral Reef")
        waitUntilShown("Old Harbor")
      }
      onNodeWithText("Coral Reef").assertDoesNotExist()
      onNodeWithText("Iron Harbor").assertDoesNotExist()
      searchField.performTextClearance()
      searchField.performTextInput("Iron")
      waitUntilShown(getString(Res.string.search_everywhere))
      onNodeWithText(getString(Res.string.search_everywhere)).performClick()
      waitUntilShown("Iron Harbor")
      searchField.performTextClearance()

      onNodeWithText(getString(Res.string.filter_favourites)).performClick()
      waitUntilGone("Iron Harbor")
      onNodeWithText("Old Harbor").assertIsDisplayed()

      onNodeWithText(getString(Res.string.filter_clear)).performScrollTo().performClick()
      waitUntilShown("Iron Harbor")

      onNodeWithText(getString(Res.string.filter_tags)).performScrollTo().performClick()
      waitUntilShown(getString(Res.string.filter_by_tags_title))
      onNodeWithText("Nautical").performClick()
      onNodeWithText("Steampunk").performClick()
      onNodeWithText("Steampunk").performClick()
      onNodeWithText(getPluralString(Res.plurals.filter_by_tags_show_lorebooks, 1, 1)).performClick()
      waitUntilGone("Iron Harbor")
      onNodeWithText("Old Harbor").assertIsDisplayed()

      searchField.performTextInput("zzzzz")
      waitUntilShown(getString(Res.string.search_no_match_lorebooks_text_filters, "zzzzz"))
      onAllNodesWithText(getString(Res.string.filter_clear)).onFirst().performScrollTo().assertIsDisplayed()
    }
  }

  @Test
  fun cuj7Step6_sortsOrderLorebookRowsCorrectly() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking {
        library.saveLorebook("Amber Tome")
        val zephyrId = library.saveLorebook("Zephyr Codex")
        library.saveLorebook("Maritime Lore")

        val charId = library.importedCharacter("Ada")
        val chats = library.koin.get<ChatRepository>()
        val defaults = chats.newChatDefaults()
        val started = assertIs<StartChatResult.Started>(
          chats.start(
            NewChat(
              characterId = charId,
              personaId = checkNotNull(defaults.personaId),
              presetId = checkNotNull(defaults.presetId),
              connectionId = defaults.connectionId,
            ),
          ),
        )
        assertEquals(
          AttachResult.Attached,
          library.koin.get<LorebookRepository>().attach(zephyrId, AttachTarget.Chat(started.chatId)),
        )
      }

      showLorebooksWorkbench(library)
      waitUntilShown("Maritime Lore")

      waitUntilOrder("Maritime Lore", "Zephyr Codex")
      waitUntilOrder("Zephyr Codex", "Amber Tome")

      onNodeWithText(getString(Res.string.sort_newest_first)).performScrollTo().performClick()
      onNodeWithText(getString(Res.string.sort_name)).performClick()
      waitUntilOrder("Amber Tome", "Maritime Lore")
      waitUntilOrder("Maritime Lore", "Zephyr Codex")

      onNodeWithText(getString(Res.string.sort_name)).performScrollTo().performClick()
      onNodeWithText(getString(Res.string.sort_last_chatted)).performClick()
      waitUntilOrder("Zephyr Codex", "Amber Tome")
      assertTrue(rowTop("Zephyr Codex") < rowTop("Amber Tome"))
      assertTrue(rowTop("Amber Tome") < rowTop("Maritime Lore"))
    }
  }

  @Test
  fun aSearchThatCantBeReadSaysSoAndRetryFindsAndCountsTheRows() {
    runSearchTest { library ->
      runBlocking { library.saveLorebook("Old Harbor") }
      showLorebooksWorkbench(library)
      waitUntilShown("Old Harbor")

      library.hideColumnsOf("lorebooks_fts")
      onNodeWithTag(SEARCH_FIELD_TEST_TAG).performTextInput("Harb")
      waitUntilShown(getString(Res.string.search_failed_headline))

      library.showColumnsAgain("lorebooks_fts")
      onNodeWithText(getString(Res.string.retry)).performClick()
      awaitNode(hasText("Old Harbor") and hasClickAction())
      awaitNode(hasText(getPluralString(Res.plurals.search_count_lorebooks, 1, 1)))
    }
  }

  @Test
  fun aSearchWhoseNextPageCantBeReadSaysSoAfterItsRowsAndRetryFindsTheRest() {
    runSearchTest { library ->
      val matches = 3 * DEFAULT_SEARCH_PAGE_SIZE + 1
      runBlocking { repeat(matches) { library.saveLorebook("Harbor $it") } }
      showLorebooksWorkbench(library)
      waitUntilShown("Harbor")
      onNodeWithTag(SEARCH_FIELD_TEST_TAG).performTextInput("Harb")
      awaitNode(hasText(getPluralString(Res.plurals.search_count_lorebooks, matches, matches)))
      val rows = onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Harbor ", substring = true)))

      library.hideColumnsOf("lorebooks_fts")
      rows.performScrollToIndex(matches - 1)
      val failure = getString(Res.string.search_failed_headline)
      waitUntilShown(failure)

      library.showColumnsAgain("lorebooks_fts")
      onNodeWithText(getString(Res.string.retry)).performScrollTo().performClick()
      val oldest = onAllNodes(hasText("Harbor 0") and hasClickAction())
      awaitOnFrames("the row of the next page") {
        rows.performScrollToIndex(matches - 1)
        oldest.fetchSemanticsNodes().isNotEmpty()
      }
      onNodeWithText(failure, substring = true).assertDoesNotExist()
    }
  }

  @Test
  fun folderDeleteConfirmationMovesLorebooksAndSubfoldersUp() = LiveLibrary.use { library ->
    runComposeUiTest {
      val folders = library.koin.get<FolderRepository>()
      val parent = assertIs<FolderCreateResult.Created>(
        runBlocking { folders.create(LibraryItemKind.Lorebook, "Atlas") },
      ).folder
      val child = assertIs<FolderCreateResult.Created>(
        runBlocking { folders.create(LibraryItemKind.Lorebook, "Islands", parentId = parent.id) },
      ).folder
      val harborId = runBlocking { library.saveLorebook("Old Harbor", folderId = parent.id) }

      showLorebooksWorkbench(library)
      waitUntilShown("Atlas")

      onNodeWithContentDescription(getString(Res.string.folder_more_for, "Atlas")).performClick()
      onNodeWithText(getString(Res.string.delete)).performClick()
      waitUntilShown(getString(Res.string.folder_delete_title, "Atlas"))
      onNodeWithText(getString(Res.string.folder_delete_action)).performClick()

      waitUntilShown("Old Harbor")
      waitUntilShown("Islands")
      assertEquals(null, runBlocking { folders.folderOf(LibraryItemKind.Lorebook, harborId).first() })
      assertTrue(runBlocking { folders.folder(child.id).first()?.parentId == null })
    }
  }

  @Test
  fun aScrolledSearchIsWhereItWasLeftAfterAVisitToAnotherTab() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking { repeat(40) { library.saveLorebook("Atlas ${it + 10}") } }
      showLorebooksWorkbench(library)
      waitFor(hasText("Atlas 49"))
      onAllNodes(hasSetTextAction()).onFirst().performTextInput("Atlas")
      waitFor(hasText(getPluralString(Res.plurals.search_count_lorebooks, 40, 40)))
      onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText("Atlas ", substring = true)))
        .performScrollToNode(hasText("Atlas 20"))
      onNodeWithText("Atlas 20").assertIsDisplayed()

      tapDestination(Res.string.destination_chats)
      waitUntilGone("Atlas 20")
      tapDestination(Res.string.destination_library)
      waitFor(hasText("Atlas 20"))

      onNodeWithText("Atlas 20").assertIsDisplayed()
    }
  }

  @Test
  fun retryAfterASearchThatDidNotRunShowsItsResultsAndCount() = LiveLibrary.use { library ->
    runComposeUiTest {
      runBlocking { library.saveLorebook("Atlas") }
      showLorebooksWorkbench(library)
      waitFor(hasText("Atlas"))
      library.makeUnreadable("lorebooks_fts")
      onAllNodes(hasSetTextAction()).onFirst().performTextInput("Atl")
      val searchFailed = hasText(getString(Res.string.search_failed_headline), substring = true)
      waitFor(searchFailed)
      library.makeReadableAgain("lorebooks_fts")

      tap(hasText(getString(Res.string.retry)))

      waitFor(hasText("Atlas"))
      waitFor(hasText(getPluralString(Res.plurals.search_count_lorebooks, 1, 1)))
      onNode(searchFailed).assertDoesNotExist()
    }
  }
}
