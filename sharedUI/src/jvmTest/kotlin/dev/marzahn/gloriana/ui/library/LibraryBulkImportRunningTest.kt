package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.DesktopPickedFolder
import dev.marzahn.gloriana.logic.bulkimport.ListedFolder
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.bulkimport.BulkImportCoordinator
import dev.marzahn.gloriana.ui.bulkimport.BulkImportOrigin
import dev.marzahn.gloriana.ui.files.FolderPicker
import dev.marzahn.gloriana.ui.files.FolderPickerFactory
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.bulkimport.openBulkImport
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.navigation.show
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.assertFalse
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.bulk_count_files_failed
import dev.marzahn.gloriana.ui.resources.bulk_import_page_folder
import dev.marzahn.gloriana.ui.resources.bulk_library_note
import dev.marzahn.gloriana.ui.resources.bulk_see_result
import dev.marzahn.gloriana.ui.resources.bulk_tile_reading
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.create_import_folder
import dev.marzahn.gloriana.ui.resources.dismiss
import dev.marzahn.gloriana.ui.resources.import_count_imported
import dev.marzahn.gloriana.ui.resources.import_count_skipped
import dev.marzahn.gloriana.ui.resources.snack_bulk_imported
import dev.marzahn.gloriana.ui.testing.BackInput
import dev.marzahn.gloriana.ui.testing.InstallBackInput
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import kotlin.io.path.writeText
import kotlin.test.Test

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class LibraryBulkImportRunningTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitForNone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  @Test
  fun leavingGridOrPageShowsOneSnackbarUntilReturn(@TempDir folder: Path) = LiveLibrary.use { library ->
    val coordinator = library.koin.get<BulkImportCoordinator>()
    lateinit var navigator: ShellNavigator
    runComposeUiTest {
      setContent {
        library.Show {
          Box(Modifier.size(412.dp, 900.dp)) {
            navigator = rememberShellNavigator(Destination.Library)
            GlorianaApp(koinEntryProvider(), navigator, EscapeKey(), messages = library.koin.get())
          }
        }
      }
      waitFor(hasText(runBlocking { getString(Res.string.add) }))
      for (fromPage in listOf(false, true)) {
        val release = CountDownLatch(1)
        val picked = object : PickedFolder {
          override val name = if (fromPage) "LeavingPage" else "LeavingGrid"
          override fun listFiles(): ListedFolder {
            release.await()
            return DesktopPickedFolder(folder).listFiles()
          }
        }
        try {
          runOnIdle {
            check(coordinator.start(BulkImportSource.Folder(picked), BulkImportOrigin.Library))
            if (fromPage) navigator.openBulkImport(BulkImportOrigin.Library)
          }
          waitFor(hasText(picked.name))
          waitForIdle()
          mainClock.autoAdvance = false
          runOnIdle { navigator.show(Destination.Settings) }
          mainClock.advanceTimeBy(48)
          waitForIdle()
          release.countDown()
          runBlocking { withTimeout(WAIT_MILLIS) { coordinator.anyImportRunning.first { !it } } }
          assertFalse(coordinator.libraryNoteDismissed.value)
        } finally {
          release.countDown()
          mainClock.autoAdvance = true
        }
        val snack = "${picked.name} wasn't imported."
        waitFor(hasText(snack))
        onNodeWithText(snack).assertIsDisplayed()
        runOnIdle { navigator.show(Destination.Library) }
        waitFor(hasText("${picked.name} wasn't imported"))
        waitForIdle()
        onNodeWithText(snack).assertDoesNotExist()
        runOnIdle { navigator.show(Destination.Settings) }
        waitForIdle()
        onNodeWithText(snack).assertDoesNotExist()
        runOnIdle { navigator.show(Destination.Library) }
      }
    }
  }

  @Test
  fun libraryReplacesRunningTileWithNoteOnlyUntilResultIsSeen() = LiveLibrary.use { library ->
    val folderDir = Files.createTempDirectory("library-bulk-running")
    val release = CountDownLatch(1)
    try {
      folderDir.resolve("alden.json").writeText(
        """{"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"Alden","description":"A sailor."}}""",
      )
      val latchedFolder = object : PickedFolder {
        override val name: String = "MyCards"

        override fun listFiles(): ListedFolder {
          release.await()
          return DesktopPickedFolder(folderDir).listFiles()
        }
      }
      library.koin.declare<FolderPickerFactory>(
        FolderPickerFactory { onPick -> FolderPicker { onPick(latchedFolder) } },
      )
      val backInput = BackInput()
      runComposeUiTest {
        setContent {
          InstallBackInput(backInput)
          library.Show {
            Box(Modifier.size(412.dp, 900.dp)) {
              GlorianaApp(
                navigator = rememberShellNavigator(Destination.Library),
                entryProvider = koinEntryProvider(),
                escapeKey = EscapeKey(),
                messages = library.koin.get(),
              )
            }
          }
        }
        val importingFolderTitle = runBlocking { getString(Res.string.bulk_import_page_folder) }
        startFolderImport(backInput, importingFolderTitle)
        assertRunningTileAndRoundTrip(backInput, importingFolderTitle)
        val coordinator = library.koin.get<BulkImportCoordinator>()
        release.countDown()
        runBlocking { withTimeout(WAIT_MILLIS) { coordinator.libraryFinished.first { it != null } } }
        assertNoteUntilResultSeen(backInput)
        Files.delete(folderDir.resolve("alden.json"))
        runOnIdle { check(coordinator.start(BulkImportSource.Folder(latchedFolder), BulkImportOrigin.Library)) }
        val failure = hasText("MyCards wasn't imported")
        waitFor(failure)
        onNodeWithText(runBlocking { getString(Res.string.bulk_see_result) }).assertIsDisplayed()
        val dismiss = runBlocking { getString(Res.string.dismiss) }
        onAllNodes(hasContentDescription(dismiss) and hasClickAction()).onFirst().performClick()
        waitForNone(failure)
        runOnIdle {
          check(coordinator.start(BulkImportSource.SillyTavernDataFolder(latchedFolder), BulkImportOrigin.Settings))
        }
        waitFor(failure)
        onNodeWithText("MyCards wasn't imported.").assertDoesNotExist()
        onNodeWithText(runBlocking { getString(Res.string.bulk_see_result) }).performClick()
        waitForNone(hasText(runBlocking { getString(Res.string.bulk_see_result) }))
        onNodeWithText("MyCards wasn't imported").assertIsDisplayed()
        runBlocking { withTimeout(WAIT_MILLIS) { coordinator.libraryNoteDismissed.first { it } } }
      }
    } finally {
      release.countDown()
      folderDir.toFile().deleteRecursively()
    }
  }

  private fun ComposeUiTest.startFolderImport(backInput: BackInput, importingFolderTitle: String) {
    val addLabel = runBlocking { getString(Res.string.add) }
    val importFolderLabel = runBlocking { getString(Res.string.create_import_folder) }
    waitFor(hasText(addLabel))
    onAllNodes(hasText(addLabel) and hasClickAction()).onFirst().performClick()
    waitFor(hasText(importFolderLabel))
    onNodeWithText(importFolderLabel).performClick()
    waitFor(hasText(importingFolderTitle))
    runOnIdle { backInput.back() }
  }

  private fun ComposeUiTest.assertRunningTileAndRoundTrip(backInput: BackInput, importingFolderTitle: String) {
    val readingTileLabel = runBlocking { getString(Res.string.bulk_tile_reading) }
    waitFor(hasText("MyCards"))
    waitFor(hasText(readingTileLabel))
    onNodeWithText("MyCards").assertIsDisplayed()
    onNodeWithText(readingTileLabel).assertIsDisplayed()

    onNodeWithText("MyCards").performClick()
    waitFor(hasText(importingFolderTitle))
    runOnIdle { backInput.back() }
    waitForNone(hasText(importingFolderTitle))
    waitFor(hasText(readingTileLabel))
  }

  private fun ComposeUiTest.assertNoteUntilResultSeen(backInput: BackInput) {
    val readingTileLabel = runBlocking { getString(Res.string.bulk_tile_reading) }
    val expectedNote = runBlocking {
      getString(
        Res.string.bulk_library_note,
        "MyCards",
        getPluralString(Res.plurals.import_count_imported, 1, 1),
        getPluralString(Res.plurals.import_count_skipped, 0, 0),
        getPluralString(Res.plurals.bulk_count_files_failed, 0, 0),
      )
    }
    val seeResultLabel = runBlocking { getString(Res.string.bulk_see_result) }
    val expectedSnack = runBlocking { getPluralString(Res.plurals.snack_bulk_imported, 1, "MyCards", 1) }

    waitForNone(hasText(readingTileLabel))
    waitFor(hasText("Alden"))
    waitFor(hasText(expectedNote))
    onNodeWithText(expectedNote).assertIsDisplayed()
    onNodeWithText(expectedSnack).assertDoesNotExist()
    onNodeWithText(seeResultLabel).assertIsDisplayed()

    onNodeWithText(seeResultLabel).performClick()
    waitFor(hasText("MyCards imported"))
    runOnIdle { backInput.back() }

    waitFor(hasText("Alden"))
    onNodeWithText(expectedNote).assertDoesNotExist()
    onNodeWithText(expectedSnack).assertDoesNotExist()
  }
}
