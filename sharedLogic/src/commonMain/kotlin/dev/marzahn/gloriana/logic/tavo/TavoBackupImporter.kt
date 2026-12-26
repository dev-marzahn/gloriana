package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.FileImportStatus
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

class TavoBackupImporter internal constructor(
  private val opener: TavoBackupOpener,
  private val databaseOpener: TavoDatabaseOpener,
  private val characters: CharacterRepository,
  private val databaseImporter: TavoDatabaseImporter,
  private val backupReads: CoroutineDispatcher = Dispatchers.IO,
) {
  suspend fun import(
    file: PickedFile,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    onProgress: (TavoImportProgress) -> Unit = {},
  ): TavoBackupImportOutcome = when (
    val opened = opener.openClosingOnCancel(file, backupReads) { scanned ->
      onProgress(
        TavoImportProgress(
          TaskProgress(done = 0, of = scanned),
          reading = true,
          kinds = emptyList(),
          buildCutReport = { TavoBackupImportReport.Empty },
        ),
      )
    }
  ) {
    is TavoBackupOpenResult.Failed -> ImportOutcome.Failed(opened.problem)
    is TavoBackupOpenResult.Opened -> opened.archive.use { archive ->
      importOpenedArchive(archive, alreadyInLibrary, onProgress)
    }
  }

  private suspend fun importOpenedArchive(
    archive: TavoBackupArchive,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    onProgress: (TavoImportProgress) -> Unit,
  ): TavoBackupImportOutcome = when (val dbOpen = databaseOpener.openClosingOnCancel(archive, backupReads)) {
    is TavoDatabaseOpenResult.Failed -> ImportOutcome.Failed(dbOpen.problem)
    TavoDatabaseOpenResult.Absent ->
      ImportOutcome.Completed(importCards(archive, alreadyInLibrary, onProgress))
    is TavoDatabaseOpenResult.Opened -> dbOpen.database.use { database ->
      databaseImporter.import(archive, database, alreadyInLibrary, onProgress)
    }
  }

  private suspend fun importCards(
    archive: TavoBackupArchive,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    onProgress: (TavoImportProgress) -> Unit,
  ): TavoBackupImportReport {
    val plan = planCharacterCards(archive)
    val total = plan.totalCount
    val recorded = arrayOfNulls<FileImportResult>(plan.importable.size)
    val buildCut = { buildReport(plan, recorded.asList()) }
    var done = plan.preSkipped.size + plan.preFailed.size
    val cardProgress = {
      val kinds = if (total > 0) {
        listOf(TavoKindProgress(TavoItemKind.Character, done, total, active = done < total))
      } else {
        emptyList()
      }
      TavoImportProgress(TaskProgress(done = done, of = total), reading = false, kinds = kinds, buildCut)
    }
    onProgress(cardProgress())
    if (plan.importable.isEmpty()) return buildReport(plan, emptyList())
    val results = characters.import(plan.importable, alreadyInLibrary) { index, status ->
      if (status is FileImportStatus.Done) {
        recorded[index] = status.result
        done++
        onProgress(cardProgress())
      }
    }
    return buildReport(plan, results)
  }

  private fun buildReport(plan: CardImportPlan, results: List<FileImportResult?>): TavoBackupImportReport {
    val imported = mutableListOf<TavoImportedItem>()
    val skipped = plan.preSkipped.toMutableList()
    val failed = plan.preFailed.toMutableList()
    for (index in plan.importable.indices) {
      val name = plan.importable[index].name
      when (val result = results.getOrNull(index)) {
        is FileImportResult.Imported -> {
          val detail = if (result.copied) TavoImportedDetail.Copied else TavoImportedDetail.New
          imported += TavoImportedItem(name, TavoItemKind.Character, result.id, detail)
        }
        is FileImportResult.Updated ->
          imported += TavoImportedItem(name, TavoItemKind.Character, result.id, TavoImportedDetail.Updated)
        FileImportResult.LeftOut ->
          skipped += TavoSkippedItem(name, TavoItemKind.Character, TavoSkipReason.DuplicateLeftOut)
        is FileImportResult.Failed ->
          failed += TavoFailedItem(name, TavoItemKind.Character, TavoItemFailure.Card(result.reason))
        null ->
          failed += TavoFailedItem(name, TavoItemKind.Character, TavoItemFailure.BackgroundTimeRanOut)
      }
    }
    return TavoBackupImportReport(imported = imported, skipped = skipped, failed = failed)
  }

  private fun planCharacterCards(archive: TavoBackupArchive): CardImportPlan {
    val importable = mutableListOf<PickedFile>()
    val preSkipped = mutableListOf<TavoSkippedItem>()
    val preFailed = mutableListOf<TavoFailedItem>()
    for (entry in archive.entries) {
      val displayName = entry.characterCardName ?: continue
      when {
        entry.unsafe ->
          preFailed += TavoFailedItem(displayName, TavoItemKind.Character, TavoItemFailure.Card(ImportFailure.Unsafe))
        entry.duplicate ->
          preSkipped += TavoSkippedItem(displayName, TavoItemKind.Character, TavoSkipReason.DuplicateArchiveEntry)
        else -> importable += ArchivePickedFile(displayName, entry, archive)
      }
    }
    return CardImportPlan(importable, preSkipped, preFailed)
  }
}

private class CardImportPlan(
  val importable: List<PickedFile>,
  val preSkipped: List<TavoSkippedItem>,
  val preFailed: List<TavoFailedItem>,
) {
  val totalCount: Int get() = importable.size + preSkipped.size + preFailed.size
}

internal class ArchivePickedFile(
  override val name: String,
  private val entry: TavoArchiveEntry,
  private val archive: TavoBackupArchive,
) : PickedFile {
  override fun open(): OpenedFile = archive.openEntry(entry)
}

private suspend fun TavoBackupOpener.openClosingOnCancel(
  file: PickedFile,
  backupReads: CoroutineDispatcher,
  onEntriesScanned: (Int) -> Unit,
): TavoBackupOpenResult {
  var opened: TavoBackupOpenResult? = null
  try {
    return withContext(backupReads) { open(file, onEntriesScanned).also { opened = it } }
  } catch (cancelled: CancellationException) {
    (opened as? TavoBackupOpenResult.Opened)?.archive?.close()
    throw cancelled
  }
}

private suspend fun TavoDatabaseOpener.openClosingOnCancel(
  archive: TavoBackupArchive,
  backupReads: CoroutineDispatcher,
): TavoDatabaseOpenResult {
  var opened: TavoDatabaseOpenResult? = null
  try {
    return withContext(backupReads) { open(archive).also { opened = it } }
  } catch (cancelled: CancellationException) {
    (opened as? TavoDatabaseOpenResult.Opened)?.database?.close()
    throw cancelled
  }
}
