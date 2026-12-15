package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.debug.FaultPoint
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.importing.FailedItem
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportProgress
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.importing.ImportedItem
import dev.marzahn.gloriana.logic.importing.KindProgress
import dev.marzahn.gloriana.logic.importing.SkippedItem
import dev.marzahn.gloriana.logic.presets.PresetSamplers
import kotlin.uuid.Uuid

interface PickedFolder {
  val name: String

  fun listFiles(): ListedFolder
}

sealed interface ListedFolder {
  data class Listed(
    val files: List<FolderFile>,
    val unreadableSubfolders: List<String> = emptyList(),
  ) : ListedFolder

  data object Unavailable : ListedFolder
}

data class FolderFile(
  val relativePath: String,
  val file: PickedFile,
)

enum class BulkSourceKind {
  Folder,
  Zip,
}

sealed interface BulkImportSource {
  val displayName: String
  val kind: BulkSourceKind

  data class Folder(val folder: PickedFolder) : BulkImportSource {
    override val displayName: String get() = folder.name
    override val kind: BulkSourceKind get() = BulkSourceKind.Folder
  }

  data class Zip(val file: PickedFile) : BulkImportSource {
    override val displayName: String get() = file.name
    override val kind: BulkSourceKind get() = BulkSourceKind.Zip
  }
}

enum class BulkItemKind {
  Character,
  Lorebook,
  Preset,
  RegexSet,
  Theme,
}

sealed interface BulkImportedDetail {
  data object New : BulkImportedDetail

  data object Copied : BulkImportedDetail

  data object Updated : BulkImportedDetail

  data class Preset(
    val credentialsSkipped: Boolean,
    val hasSamplers: Boolean,
  ) : BulkImportedDetail

  data class RegexSet(val replacementCount: Int) : BulkImportedDetail
}

typealias BulkImportedItem = ImportedItem<BulkItemKind, BulkImportedDetail>

enum class BulkSkipReason {
  DuplicateLeftOut,
  AlreadyInLibrary,
  UnsupportedKind,
}

typealias BulkSkippedItem = SkippedItem<BulkItemKind, BulkSkipReason>

enum class BulkSizeLimit {
  CardJson,
  JsonFile,
  ZipEntryCount,
  ZipEntrySize,
}

sealed interface BulkFileFailure {
  data object CantBeOpened : BulkFileFailure

  data class Damaged(val asKind: DamagedAs) : BulkFileFailure

  data object NotSupported : BulkFileFailure

  data class TooLarge(val limit: BulkSizeLimit) : BulkFileFailure

  data object Unsafe : BulkFileFailure

  data object StorageFull : BulkFileFailure

  data object CouldNotSave : BulkFileFailure

  data object BackgroundTimeRanOut : BulkFileFailure
}

typealias BulkFailedFile = FailedItem<BulkItemKind?, BulkFileFailure>

val BulkFailedFile.path: String get() = name

data class QueuedSamplerOffer(
  val presetId: Uuid,
  val presetName: String,
  val samplers: PresetSamplers,
)

data class BulkImportReport(
  val imported: List<BulkImportedItem>,
  val skipped: List<BulkSkippedItem>,
  val failed: List<BulkFailedFile>,
  val samplerOffers: List<QueuedSamplerOffer> = emptyList(),
) {
  companion object {
    val Empty = BulkImportReport(emptyList(), emptyList(), emptyList(), emptyList())
  }
}

typealias BulkKindProgress = KindProgress<BulkItemKind>

typealias BulkImportProgress = ImportProgress<BulkItemKind, BulkImportReport>

enum class BulkImportProblem {
  CantBeOpened,
  Empty,
  Damaged,
  Unsafe,
  TooManyEntries,
  StorageFull,
  CouldNotSave,
}

typealias BulkImportOutcome = ImportOutcome<BulkImportReport, BulkImportProblem>

typealias BulkImportState = ImportTaskState<BulkSourceKind, BulkItemKind, BulkImportReport, BulkImportProblem>

enum class BulkImportWritePoint : FaultPoint {
  AfterItemSavedInBatch,
  ;

  override val key: String get() = "bulkimport.$name"
}
