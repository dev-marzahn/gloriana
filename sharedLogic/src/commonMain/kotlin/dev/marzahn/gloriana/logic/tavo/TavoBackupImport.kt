package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import kotlin.uuid.Uuid

enum class TavoItemKind {
  Character,
}

data class TavoImportedItem(
  val name: String,
  val kind: TavoItemKind,
  val id: Uuid,
  val updated: Boolean,
)

enum class TavoSkipReason {
  DuplicateLeftOut,
  DuplicateArchiveEntry,
}

data class TavoSkippedItem(
  val name: String,
  val kind: TavoItemKind,
  val reason: TavoSkipReason,
)

sealed interface TavoItemFailure {
  data class Card(val reason: ImportFailure) : TavoItemFailure

  data object BackgroundTimeRanOut : TavoItemFailure
}

data class TavoFailedItem(
  val name: String,
  val kind: TavoItemKind,
  val reason: TavoItemFailure,
)

data class TavoBackupImportReport(
  val imported: List<TavoImportedItem>,
  val skipped: List<TavoSkippedItem>,
  val failed: List<TavoFailedItem>,
) {
  companion object {
    val Empty = TavoBackupImportReport(emptyList(), emptyList(), emptyList())
  }
}

class TavoImportProgress(
  val progress: TaskProgress,
  private val buildCutReport: () -> TavoBackupImportReport = { TavoBackupImportReport.Empty },
) {
  fun cutReport(): TavoBackupImportReport = buildCutReport()
}

sealed interface TavoBackupImportOutcome {
  data class Completed(val report: TavoBackupImportReport) : TavoBackupImportOutcome

  data class Cut(val report: TavoBackupImportReport) : TavoBackupImportOutcome

  data class Failed(val problem: TavoBackupProblem) : TavoBackupImportOutcome
}

sealed interface TavoBackupImportState {
  data object Idle : TavoBackupImportState

  data class Running(
    val fileName: String,
    val progress: TaskProgress,
    val question: AlreadyInLibrary? = null,
  ) : TavoBackupImportState

  data class Finished(
    val fileName: String,
    val outcome: TavoBackupImportOutcome,
  ) : TavoBackupImportState
}
