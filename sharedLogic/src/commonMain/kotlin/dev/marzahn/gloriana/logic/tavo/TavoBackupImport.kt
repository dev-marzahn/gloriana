package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.importing.FailedItem
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportProgress
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.importing.ImportedItem
import dev.marzahn.gloriana.logic.importing.KindProgress
import dev.marzahn.gloriana.logic.importing.SkippedItem

enum class TavoItemKind {
  Character,
  Persona,
  Lorebook,
  Preset,
  RegexSet,
  Chat,
  ApiKey,
}

sealed interface TavoImportedDetail {
  data object New : TavoImportedDetail

  data object Copied : TavoImportedDetail

  data object Updated : TavoImportedDetail

  data class ChatMessages(val count: Int) : TavoImportedDetail
}

typealias TavoImportedItem = ImportedItem<TavoItemKind, TavoImportedDetail>

val TavoImportedItem.updated: Boolean get() = detail == TavoImportedDetail.Updated

typealias TavoKindProgress = KindProgress<TavoItemKind>

enum class TavoSkipReason {
  DuplicateLeftOut,
  DuplicateArchiveEntry,
  AlreadyInLibrary,
  ApiKeysNotImported,
}

typealias TavoSkippedItem = SkippedItem<TavoItemKind, TavoSkipReason>

sealed interface TavoItemFailure {
  data class Card(val reason: ImportFailure) : TavoItemFailure

  data class UnknownEnumValue(val field: String, val value: String) : TavoItemFailure

  data class MissingCharacter(val characterName: String?) : TavoItemFailure

  data object Damaged : TavoItemFailure

  data object StorageFull : TavoItemFailure

  data object CouldNotSave : TavoItemFailure

  data object BackgroundTimeRanOut : TavoItemFailure
}

typealias TavoFailedItem = FailedItem<TavoItemKind, TavoItemFailure>

data class TavoBackupImportReport(
  val imported: List<TavoImportedItem>,
  val skipped: List<TavoSkippedItem>,
  val failed: List<TavoFailedItem>,
) {
  companion object {
    val Empty = TavoBackupImportReport(emptyList(), emptyList(), emptyList())
  }
}

typealias TavoImportProgress = ImportProgress<TavoItemKind, TavoBackupImportReport>

typealias TavoBackupImportOutcome = ImportOutcome<TavoBackupImportReport, TavoBackupProblem>

typealias TavoBackupImportState = ImportTaskState<Unit, TavoItemKind, TavoBackupImportReport, TavoBackupProblem>
