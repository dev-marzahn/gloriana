package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskHolder
import dev.marzahn.gloriana.logic.tasks.ImportSource
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class BulkImports(
  private val importer: BulkImporter,
  runner: TaskRunner,
  log: ProblemLog,
) {
  private val holder = ImportTaskHolder<BulkSourceKind, BulkItemKind, BulkImportReport, BulkImportProblem>(
    runner = runner,
    log = log,
    logMessage = "A bulk import failed",
    emptyReport = BulkImportReport.Empty,
    onUnexpectedFailure = { latest, _ ->
      val partial = latest.takeIf { !it.reading }?.failureReport()
      ImportOutcome.Failed(BulkImportProblem.CouldNotSave, partialReport = partial)
    },
  )

  val state: StateFlow<BulkImportState> get() = holder.state

  val backgroundRefused: Flow<Boolean> get() = holder.backgroundRefused

  fun start(source: BulkImportSource): Job? = holder.start(
    sourceName = source.displayName,
    meta = source.kind,
    noticeSource = ImportSource.Bulk(source.displayName),
  ) { ask, onProgress ->
    importer.import(source, ask, onProgress, onSourceKind = holder::updateMeta)
  }

  fun answer(answer: AlreadyInLibraryAnswer) = holder.answer(answer)

  fun dismiss() = holder.dismiss()
}
