package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterSaves
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.folders.ItemFolderResult
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.folders.LibraryFolderController
import dev.marzahn.gloriana.ui.folders.MoveToFolderPicker
import dev.marzahn.gloriana.ui.folders.createAndMoveItem
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LocalSafeArea
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.move_to_folder_moved
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.tags_field_placeholder
import dev.marzahn.gloriana.ui.resources.tags_field_remove
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val WAIT_MS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
class CharacterPageTagsTest {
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

  @HeavyUi
  @Test
  fun characterPageEditsTagsReusesExistingCaseAndRemovesChip() = LiveLibrary.use { library ->
    runComposeUiTest {
      val tagsRepo = library.koin.get<TagRepository>()
      val charId = runBlocking {
        tagsRepo.create("Fantasy")
        val id = library.koin.get<IdFactory>().newId()
        library.koin.get<CharacterSaves>().create(
          id,
          CharacterDraft(
            fields = CharacterFields(name = "Ada"),
            tagsText = "classic",
          ),
        )
        id
      }

      showWorkbench(library)
      waitUntil(timeoutMillis = WAIT_MS) { onAllNodesWithText("Ada").fetchSemanticsNodes().isNotEmpty() }
      onNodeWithText("Ada").performClick()

      val placeholder = getString(Res.string.tags_field_placeholder)
      waitUntil(timeoutMillis = WAIT_MS) { onAllNodesWithText(placeholder).fetchSemanticsNodes().isNotEmpty() }

      onNodeWithText(placeholder).performScrollTo().performClick()
      onNode(hasSetTextAction() and isFocused()).performTextInput("fantasy")
      onNode(hasSetTextAction() and isFocused()).performKeyInput { pressKey(Key.Enter) }

      waitUntil(timeoutMillis = WAIT_MS) { onAllNodesWithText("Fantasy").fetchSemanticsNodes().isNotEmpty() }
      onNodeWithText("Fantasy").assertIsDisplayed()

      onNode(hasSetTextAction() and isFocused()).performTextInput("adventure,")
      waitUntil(timeoutMillis = WAIT_MS) { onAllNodesWithText("adventure").fetchSemanticsNodes().isNotEmpty() }

      val removeClassic = getString(Res.string.tags_field_remove, "classic")
      onNodeWithContentDescription(removeClassic).performScrollTo().performClick()
      waitUntil(timeoutMillis = WAIT_MS) {
        onAllNodes(hasContentDescription(removeClassic)).fetchSemanticsNodes().isEmpty()
      }

      onNodeWithText(getString(Res.string.save)).performScrollTo().performClick()
      waitUntil(timeoutMillis = WAIT_MS) {
        runBlocking {
          tagsRepo.tagsOf(LibraryItemKind.Character, charId).first().map { it.name } == listOf("Fantasy", "adventure")
        }
      }
      val stored = runBlocking { tagsRepo.tagsOf(LibraryItemKind.Character, charId).first().map { it.name } }
      assertEquals(listOf("Fantasy", "adventure"), stored)
      assertEquals(1, runBlocking { tagsRepo.tags().first().count { it.name.equals("fantasy", ignoreCase = true) } })
    }
  }

  @HeavyUi
  @Test
  fun newCharacterPlacedInFolderStaysAtTopLevelAfterMoveAndRecomposition() = LiveLibrary.use { library ->
    runComposeUiTest {
      val folders = library.koin.get<FolderRepository>()
      val ids = library.koin.get<IdFactory>()
      val folder = runBlocking {
        assertIs<FolderCreateResult.Created>(folders.create(LibraryItemKind.Character, "Stories")).folder
      }
      val opening = Opening.fresh(ids)
      val route = NewCharacterRoute(opening, targetFolderId = folder.id, folderName = folder.name)
      var epoch by mutableIntStateOf(0)
      var settledEpoch by mutableIntStateOf(-1)

      setContent {
        library.Show {
          GlorianaTheme(widthClass = WidthClass.Expanded) {
            val navigator = rememberShellNavigator(Destination.Library)
            CompositionLocalProvider(LocalShellNavigator provides navigator) {
              key(epoch) {
                LaunchedEffect(Unit) { settledEpoch = epoch }
                Box(Modifier.size(1000.dp, 760.dp)) {
                  CharacterScreen(route)
                }
              }
            }
          }
        }
      }

      val nameLabel = getString(Res.string.field_name)
      waitUntil(timeoutMillis = WAIT_MS) { onAllNodesWithText(nameLabel).fetchSemanticsNodes().isNotEmpty() }
      onAllNodes(hasSetTextAction()).onFirst().performClick()
      onNode(hasSetTextAction() and isFocused()).performTextInput("Lyra")
      onNodeWithText(getString(Res.string.save)).performScrollTo().performClick()

      waitUntil(timeoutMillis = WAIT_MS) {
        runBlocking { folders.folderOf(LibraryItemKind.Character, opening.id).first() == folder.id }
      }

      runBlocking {
        assertEquals(ItemFolderResult.Moved, folders.moveItem(LibraryItemKind.Character, opening.id, null))
      }
      assertNull(runBlocking { folders.folderOf(LibraryItemKind.Character, opening.id).first() })

      epoch++
      waitForIdle()
      waitUntil(timeoutMillis = WAIT_MS) {
        settledEpoch == epoch && onAllNodesWithText(nameLabel).fetchSemanticsNodes().isNotEmpty()
      }
      waitForIdle()

      assertNull(runBlocking { folders.folderOf(LibraryItemKind.Character, opening.id).first() })
    }
  }

  @Test
  fun createFolderAndMoveReportsCreatedFolderNameInSnackbar() = LiveLibrary.use { library ->
    runBlocking {
      val folders = library.koin.get<FolderRepository>()
      val messages = library.koin.get<AppMessages>()
      val charId = library.koin.get<IdFactory>().newId()
      library.koin.get<CharacterSaves>().create(
        charId,
        CharacterDraft(fields = CharacterFields(name = "Ada")),
      )

      val controllerScope = CoroutineScope(coroutineContext + SupervisorJob())
      try {
        val controller = LibraryFolderController(LibraryItemKind.Character, folders, messages, controllerScope)
        var done = false
        controller.createAndMoveItem(charId, "Ada", "Heroes") { done = true }
        val shown = messages.messages.first()
        assertEquals(true, done)
        assertEquals(getString(Res.string.move_to_folder_moved, "Ada", "Heroes"), shown.text)
      } finally {
        controllerScope.cancel()
      }
    }
  }

  @HeavyUi
  @Test
  fun pickingExistingFolderInMoveToFolderPickerReportsFolderNameInSnackbar() = LiveLibrary.use { library ->
    val folders = library.koin.get<FolderRepository>()
    val messages = library.koin.get<AppMessages>()
    val charId = library.koin.get<IdFactory>().newId()
    val fantasy = runBlocking {
      library.koin.get<CharacterSaves>().create(
        charId,
        CharacterDraft(fields = CharacterFields(name = "Ada")),
      )
      (folders.create(LibraryItemKind.Character, "Fantasy") as FolderCreateResult.Created).folder
    }

    runComposeUiTest {
      val controllerScope = CoroutineScope(SupervisorJob())
      val controller = LibraryFolderController(LibraryItemKind.Character, folders, messages, controllerScope)
      try {
        setContent {
          CompositionLocalProvider(LocalSafeArea provides WindowInsets(0)) {
            GlorianaTheme(widthClass = WidthClass.Expanded) {
              val targets by controller.moveTargets(currentFolderId = null).collectAsState(emptyList())
              MoveToFolderPicker(
                subjectName = "Ada",
                rootLabel = "All Characters",
                targets = targets,
                onPickFolder = { target -> controller.moveItem(charId, "Ada", target.folder) },
                onNewFolder = {},
                onDismiss = {},
              )
            }
          }
        }
        waitUntil(timeoutMillis = WAIT_MS) { onAllNodesWithText("Fantasy").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Fantasy").performClick()

        val shown = runBlocking { messages.messages.first() }
        val expected = runBlocking { getString(Res.string.move_to_folder_moved, "Ada", "Fantasy") }
        assertEquals(expected, shown.text)
        assertEquals(fantasy.id, runBlocking { folders.folderOf(LibraryItemKind.Character, charId).first() })
      } finally {
        controllerScope.cancel()
      }
    }
  }
}
