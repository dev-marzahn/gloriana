package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile

data class TavoArchiveEntry(
  val index: Int,
  val path: String?,
  val characterCardName: String?,
  val size: Long,
  val isDirectory: Boolean,
  val unsafe: Boolean,
  val duplicate: Boolean,
)

interface TavoBackupArchive : AutoCloseable {
  val info: TavoBackupInfo

  val entries: List<TavoArchiveEntry>

  val maxDatabaseBytes: Long

  fun openEntry(entry: TavoArchiveEntry): OpenedFile
}

sealed interface TavoBackupProblem {
  data object CantBeOpened : TavoBackupProblem

  data object NotATavoBackup : TavoBackupProblem

  data object Damaged : TavoBackupProblem

  data object Unsafe : TavoBackupProblem

  data class NewerFormat(
    val databaseFormat: Int,
    val minimumRestoreVersion: TavoVersion,
  ) : TavoBackupProblem

  data class NotEnoughStorage(val neededBytes: Long) : TavoBackupProblem

  data class UnsupportedPageSize(val pageSize: Int) : TavoBackupProblem
}

sealed interface TavoBackupOpenResult {
  class Opened(val archive: TavoBackupArchive) : TavoBackupOpenResult

  data class Failed(val problem: TavoBackupProblem) : TavoBackupOpenResult
}

interface TavoBackupOpener {
  fun open(file: PickedFile, onEntriesScanned: (Int) -> Unit = {}): TavoBackupOpenResult
}
