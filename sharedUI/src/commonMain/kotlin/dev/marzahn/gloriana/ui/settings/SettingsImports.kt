package dev.marzahn.gloriana.ui.settings

import dev.marzahn.gloriana.logic.bulkimport.BulkImportReport
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.importing.reportOrNull
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportReport
import dev.marzahn.gloriana.ui.bulkimport.BulkImportCoordinator
import dev.marzahn.gloriana.ui.bulkimport.BulkImportOrigin
import dev.marzahn.gloriana.ui.settings.tavo.TavoImportCoordinator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

sealed interface ImportRowState {
  data object Idle : ImportRowState

  data object Disabled : ImportRowState

  data object Reading : ImportRowState

  data class Running(val done: Int, val of: Int) : ImportRowState

  data class Finished(val imported: Int, val skipped: Int, val failed: Int) : ImportRowState

  data object FinishedFailed : ImportRowState
}

data class ImportRows(
  val sillyTavern: ImportRowState = ImportRowState.Idle,
  val tavo: ImportRowState = ImportRowState.Idle,
)

class SettingsImports(private val tavoImport: TavoImportCoordinator, private val bulkImport: BulkImportCoordinator) {
  private val sillyTavernRow: Flow<ImportRowState> =
    combine(
      bulkImport.viewFor(BulkImportOrigin.Settings).state,
      bulkImport.state,
      bulkImport.otherImportRunning,
    ) { shown, current, otherRunning ->
      val anyRunning = otherRunning || current is ImportTaskState.Running
      val disabled = anyRunning && shown !is ImportTaskState.Running
      if (disabled) ImportRowState.Disabled else shown.row(BulkImportReport::counts)
    }

  private val tavoRow: Flow<ImportRowState> =
    combine(tavoImport.state, tavoImport.otherImportRunning) { current, otherRunning ->
      val disabled = otherRunning && current is ImportTaskState.Idle
      if (disabled) ImportRowState.Disabled else current.row(TavoBackupImportReport::counts)
    }

  val rows: Flow<ImportRows> = combine(sillyTavernRow, tavoRow, ::ImportRows)

  fun startSillyTavern(folder: PickedFolder): Boolean =
    bulkImport.start(BulkImportSource.SillyTavernDataFolder(folder), BulkImportOrigin.Settings)

  fun startTavo(file: PickedFile): Boolean = tavoImport.start(file)

  fun onSettingsShown(shown: Boolean) = tavoImport.onSettingsShown(shown)
}

private fun <Report : Any> ImportTaskState<*, *, Report, *>.row(
  count: (Report) -> ImportRowState.Finished,
): ImportRowState = when (this) {
  ImportTaskState.Idle -> ImportRowState.Idle
  is ImportTaskState.Running ->
    if (reading || progress.of == 0) ImportRowState.Reading else ImportRowState.Running(progress.done, progress.of)
  is ImportTaskState.Finished -> outcome.reportOrNull()?.let(count) ?: ImportRowState.FinishedFailed
}

private fun BulkImportReport.counts() = finished(imported, skipped, failed)

private fun TavoBackupImportReport.counts() = finished(imported, skipped, failed)

private fun finished(imported: List<*>, skipped: List<*>, failed: List<*>) =
  ImportRowState.Finished(imported.size, skipped.size, failed.size)
