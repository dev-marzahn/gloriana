package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import kotlin.uuid.Uuid

enum class TavoItemKind {
  Character,
  Persona,
  Lorebook,
  Preset,
  RegexScript,
  Chat,
  ApiKey,
}

sealed interface TavoImportedDetail {
  data object New : TavoImportedDetail

  data object Copied : TavoImportedDetail

  data object Updated : TavoImportedDetail

  data class ChatMessages(val count: Int) : TavoImportedDetail
}

data class TavoImportedItem(
  val name: String,
  val kind: TavoItemKind,
  val id: Uuid,
  val detail: TavoImportedDetail,
) {
  val updated: Boolean get() = detail == TavoImportedDetail.Updated
}

data class TavoKindProgress(
  val kind: TavoItemKind,
  val done: Int,
  val total: Int,
  val active: Boolean,
)

enum class TavoSkipReason {
  DuplicateLeftOut,
  DuplicateArchiveEntry,
  AlreadyInLibrary,
  NotSupportedYet,
  ApiKeysNotImported,
}

data class TavoSkippedItem(
  val name: String,
  val kind: TavoItemKind,
  val reason: TavoSkipReason,
  val count: Int = 1,
)

sealed interface TavoItemFailure {
  data class Card(val reason: ImportFailure) : TavoItemFailure

  data class UnknownEnumValue(val field: String, val value: String) : TavoItemFailure

  data class MissingCharacter(val characterName: String?) : TavoItemFailure

  data object Damaged : TavoItemFailure

  data object StorageFull : TavoItemFailure

  data object CouldNotSave : TavoItemFailure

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
  val reading: Boolean,
  val kinds: List<TavoKindProgress>,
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
    val reading: Boolean,
    val kinds: List<TavoKindProgress>,
    val question: AlreadyInLibrary? = null,
  ) : TavoBackupImportState

  data class Finished(
    val fileName: String,
    val outcome: TavoBackupImportOutcome,
  ) : TavoBackupImportState
}
