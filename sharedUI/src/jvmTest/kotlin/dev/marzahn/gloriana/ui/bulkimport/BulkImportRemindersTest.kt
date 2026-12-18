package dev.marzahn.gloriana.ui.bulkimport

import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.BulkImports
import dev.marzahn.gloriana.logic.bulkimport.DesktopPickedFolder
import dev.marzahn.gloriana.logic.bulkimport.ListedFolder
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.ui.files.ActiveImports
import dev.marzahn.gloriana.ui.files.RunningImport
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BulkImportRemindersTest {
  @Test
  fun aQuickPresetImportClearsBothRemindersBeforeMainResumes(@TempDir folder: Path) = LiveLibrary.use { library ->
    val coordinator = library.koin.get<BulkImportCoordinator>()
    val active = library.koin.get<ActiveImports>()
    val messages = library.koin.get<AppMessages>()
    runBlocking(Dispatchers.Main) {
      assertTrue(coordinator.start(BulkImportSource.Folder(DesktopPickedFolder(folder)), BulkImportOrigin.Library))
      withTimeout(5_000) {
        coordinator.anyImportRunning.first { !it }
        val message = messages.messages.first()
        assertFalse(coordinator.libraryNoteDismissed.value)
        checkNotNull(active.claim(RunningImport.Presets, reentrant = false)).release()
        assertTrue(coordinator.libraryNoteDismissed.value)
        assertTrue(message.dismissed.isCompleted)
      }
    }
  }

  @Test
  fun refusedBulkStartKeepsBothReminders(@TempDir folder: Path) = LiveLibrary.use { library ->
    val coordinator = library.koin.get<BulkImportCoordinator>()
    val imports = library.koin.get<BulkImports>()
    val source = BulkImportSource.Folder(DesktopPickedFolder(folder))
    val release = CountDownLatch(1)
    val busy = object : PickedFolder {
      override val name = "busy"
      override fun listFiles(): ListedFolder {
        release.await()
        return ListedFolder.Unavailable
      }
    }
    runBlocking(Dispatchers.Main) {
      withTimeout(5_000) {
        assertTrue(coordinator.start(source, BulkImportOrigin.Library))
        coordinator.anyImportRunning.first { !it }
        val message = library.koin.get<AppMessages>().messages.first()
        val running = checkNotNull(imports.start(BulkImportSource.Folder(busy)))
        try {
          assertFalse(coordinator.start(source, BulkImportOrigin.Library))
          assertFalse(coordinator.libraryNoteDismissed.value)
          assertFalse(message.dismissed.isCompleted)
        } finally {
          release.countDown()
          running.join()
        }
      }
    }
  }

  @Test
  fun identicalFailuresReleaseTheLeaseEvenWhenMainMissesProgress(@TempDir folder: Path) = LiveLibrary.use { library ->
    val coordinator = library.koin.get<BulkImportCoordinator>()
    val source = BulkImportSource.Folder(DesktopPickedFolder(folder))
    repeat(2) {
      runBlocking(Dispatchers.Main) {
        assertTrue(coordinator.start(source, BulkImportOrigin.Library))
        runBlocking { withTimeout(5_000) { coordinator.state.first { it is ImportTaskState.Finished } } }
      }
      runBlocking { withTimeout(5_000) { coordinator.anyImportRunning.first { !it } } }
      assertFalse(coordinator.libraryNoteDismissed.value)
    }
  }
}
