package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskHolder
import dev.marzahn.gloriana.logic.tasks.ImportSource
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class TavoBackupImports(
  private val importer: TavoBackupImporter,
  runner: TaskRunner,
  log: ProblemLog,
) {
  private val holder = ImportTaskHolder<Unit, TavoItemKind, TavoBackupImportReport, TavoBackupProblem>(
    runner = runner,
    log = log,
    logMessage = "A Tavo backup import failed",
    emptyReport = TavoBackupImportReport.Empty,
    onUnexpectedFailure = { _, _ -> ImportOutcome.Failed(TavoBackupProblem.Damaged) },
  )

  val state: StateFlow<TavoBackupImportState> get() = holder.state

  val backgroundRefused: Flow<Boolean> get() = holder.backgroundRefused

  fun start(file: PickedFile): Job? = holder.start(
    sourceName = file.name,
    meta = Unit,
    noticeSource = ImportSource.TavoBackup,
  ) { ask, onProgress ->
    importer.import(file, ask, onProgress)
  }

  fun answer(answer: AlreadyInLibraryAnswer) = holder.answer(answer)

  fun dismiss() = holder.dismiss()
}
