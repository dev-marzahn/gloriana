package dev.marzahn.gloriana.ui.settings

import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.DesktopPickedFolder
import dev.marzahn.gloriana.logic.bulkimport.ListedFolder
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.ui.bulkimport.BulkImportCoordinator
import dev.marzahn.gloriana.ui.bulkimport.BulkImportOrigin
import dev.marzahn.gloriana.ui.files.ActiveImports
import dev.marzahn.gloriana.ui.files.RunningImport
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

private class HeldFolder : PickedFolder {
  private val released = CountDownLatch(1)

  override val name = "Held"

  override fun listFiles(): ListedFolder {
    released.await()
    return ListedFolder.Unavailable
  }

  fun release() = released.countDown()
}

class SillyTavernImportRowTest {
  private suspend fun LiveLibrary.awaitRow(expected: ImportRowState) {
    withTimeout(WAIT_MILLIS) { koin.get<SettingsImports>().rows.first { it.sillyTavern == expected } }
  }

  private suspend fun LiveLibrary.finishSillyTavernImportOf(emptyFolder: Path) {
    assertTrue(koin.get<SettingsImports>().startSillyTavern(DesktopPickedFolder(emptyFolder)))
    awaitRow(ImportRowState.FinishedFailed)
    withTimeout(WAIT_MILLIS) { koin.get<BulkImportCoordinator>().anyImportRunning.first { !it } }
  }

  @Test
  fun aRunningFolderImportDisablesTheRowUntilItEndsThenTheEarlierResultShows(@TempDir emptyFolder: Path) =
    LiveLibrary.use { library ->
      val held = HeldFolder()
      runBlocking(Dispatchers.Main) {
        library.finishSillyTavernImportOf(emptyFolder)
        try {
          val folderImport = BulkImportSource.Folder(held)
          assertTrue(library.koin.get<BulkImportCoordinator>().start(folderImport, BulkImportOrigin.Library))
          library.awaitRow(ImportRowState.Disabled)
        } finally {
          held.release()
        }
        library.awaitRow(ImportRowState.FinishedFailed)
      }
    }

  @Test
  fun aRunningPresetImportDisablesTheRowUntilItEndsThenTheEarlierResultShows(@TempDir emptyFolder: Path) =
    LiveLibrary.use { library ->
      runBlocking(Dispatchers.Main) {
        library.finishSillyTavernImportOf(emptyFolder)
        val presetImport = checkNotNull(
          library.koin.get<ActiveImports>().claim(RunningImport.Presets, reentrant = false),
        )
        library.awaitRow(ImportRowState.Disabled)
        presetImport.release()
        library.awaitRow(ImportRowState.FinishedFailed)
      }
    }
}
