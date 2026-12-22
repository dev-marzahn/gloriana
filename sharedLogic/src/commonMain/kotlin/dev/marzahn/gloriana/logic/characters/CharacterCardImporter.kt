package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.app.FallbackLog
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.AssetWriteLock
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.storage.CharacterContent
import dev.marzahn.gloriana.logic.characters.storage.CharacterDao
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrite
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.characters.storage.isReadable
import dev.marzahn.gloriana.logic.characters.storage.keptLorebook
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.characters.storage.toSummary
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.tags.tagKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

internal class CharacterCardImporter(
  private val dao: CharacterDao,
  private val writes: CharacterWrites,
  private val reader: CardReader,
  private val hold: ImportHold,
  private val assetLock: AssetWriteLock,
  private val cardLorebooks: CardLorebookStore,
  private val problemLog: ProblemLog,
) {
  suspend fun importFiles(
    files: List<PickedFile>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    listener: ImportStatusListener,
    folderId: Uuid? = null,
  ): List<FileImportResult> = importAll(
    items = files.map { file -> CardImportEntry(file.name) { reader.read(file) } },
    alreadyInLibrary = alreadyInLibrary,
    listener = listener,
    folderId = folderId,
  )

  suspend fun importCards(
    cards: List<CardJsonWithAvatar>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    listener: ImportStatusListener,
  ): List<FileImportResult> = importAll(
    items = cards.map { item ->
      CardImportEntry(item.name) { reader.readWithCardJson(item.cardJson, item.avatarFile) }
    },
    alreadyInLibrary = alreadyInLibrary,
    listener = listener,
  )

  private suspend fun importAll(
    items: List<CardImportEntry>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    listener: ImportStatusListener,
    folderId: Uuid? = null,
  ): List<FileImportResult> = assetLock.whileImporting {
    items.indices.forEach { listener.onStatus(it, FileImportStatus.Waiting) }
    val answers = PickAnswers(alreadyInLibrary)
    items.mapIndexed { index, item ->
      listener.onStatus(index, FileImportStatus.Importing)
      val result = importOne(item, filesLeft = items.size - index - 1, answers, folderId)
      listener.onStatus(index, FileImportStatus.Done(result))
      result
    }
  }

  private suspend fun importOne(
    item: CardImportEntry,
    filesLeft: Int,
    answers: PickAnswers,
    folderId: Uuid?,
  ): FileImportResult {
    hold.awaitRelease(item.name)
    return when (val read = readClosingOnCancel(item.read)) {
      is CardFileRead.Failed -> FileImportResult.Failed(read.reason)
      is CardFileRead.Card -> read.card.use { card ->
        val question = matchFor(card, item.name, filesLeft)
        val decision = if (question == null) {
          ImportDecision.New
        } else {
          when (answers.choiceFor(question)) {
            AlreadyInLibraryChoice.Copy -> ImportDecision.Copy
            AlreadyInLibraryChoice.Update -> ImportDecision.UpdateMatch
            AlreadyInLibraryChoice.Cancel -> ImportDecision.LeaveOut
          }
        }
        write(card, decision, folderId)
      }
    }
  }

  internal suspend fun matchFor(card: ImportedCard, fileName: String, filesLeft: Int): AlreadyInLibrary? {
    val match = readableMatch(card.parsed.fields) ?: return null
    return AlreadyInLibrary(
      fileName,
      match.summary,
      filesLeft,
      lorebooks = cardLorebooks.onUpdate(match.summary.id, kept = match.keptLorebook, fromFile = card.lorebook),
      fileHoldsNoFiles = card is ImportedCard.JsonOnly,
    )
  }

  internal suspend fun commitCardAssets(card: ImportedCard): ImportFailure? =
    commitAssets(card, problemLog)

  internal suspend fun writeCommittedCard(
    card: ImportedCard,
    decision: ImportDecision,
    extraTags: List<String> = emptyList(),
  ): FileImportResult = writeRows(card, decision, extraTags)

  private suspend fun readableMatch(fields: CharacterFields): ReadableMatch? {
    val summary = dao.lastImportedMatch(matchKey(fields.name), matchKey(fields.creator))?.toSummary()
    val rows = summary?.let { dao.rows(it.id) }
    return if (summary != null && rows != null && rows.isReadable()) {
      ReadableMatch(summary, rows.keptLorebook()?.lorebook)
    } else {
      null
    }
  }

  private suspend fun write(card: ImportedCard, decision: ImportDecision, folderId: Uuid?): FileImportResult =
    when (decision) {
      ImportDecision.LeaveOut -> FileImportResult.LeftOut
      else -> commitAssets(card, problemLog)?.let { FileImportResult.Failed(it) }
        ?: writeRows(card, decision, folderId = folderId)
    }

  private suspend fun writeRows(
    card: ImportedCard,
    decision: ImportDecision,
    extraTags: List<String> = emptyList(),
    folderId: Uuid? = null,
  ): FileImportResult {
    if (decision == ImportDecision.LeaveOut) return FileImportResult.LeftOut
    fun freshContent() = card.newCharacter().withExtraTags(extraTags).copy(folderId = folderId)
    return savingRows {
      when (decision) {
        ImportDecision.New, ImportDecision.Copy ->
          FileImportResult.Imported(writes.insert(freshContent()), copied = decision == ImportDecision.Copy)
        ImportDecision.UpdateMatch -> when (
          val written = writes.replaceMatchOrInsert(
            card.parsed.fields,
            { previous -> card.replacing(previous).withExtraTags(extraTags) },
            ::freshContent,
          )
        ) {
          is CharacterWrite.Inserted -> FileImportResult.Imported(written.id, copied = false)
          is CharacterWrite.Replaced -> FileImportResult.Updated(written.id)
        }
        ImportDecision.LeaveOut -> FileImportResult.LeftOut
      }
    }
  }

  private suspend fun savingRows(write: suspend () -> FileImportResult): FileImportResult =
    failingAs({ error ->
      FileImportResult.Failed(recordedSaveFailure(problemLog, "character import save failed", error))
    }, write)
}

private fun CharacterContent.withExtraTags(extraTags: List<String>): CharacterContent {
  if (extraTags.isEmpty()) return this
  val merged = (extraTags + tags)
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .distinctBy(::tagKey)
  return copy(tags = merged)
}

private class CardImportEntry(val name: String, val read: () -> CardFileRead)

internal suspend fun commitAssets(card: ImportedCard, problemLog: ProblemLog): ImportFailure? = failingAs({ error ->
  recordedSaveFailure(problemLog, "character import asset commit failed", error)
}) {
  withContext(Dispatchers.IO) { card.commit() }
  null
}

private fun recordedSaveFailure(problemLog: ProblemLog, problem: String, error: Exception): ImportFailure =
  if (error.isStorageFull()) {
    FallbackLog.record(error)
    ImportFailure.StorageFull
  } else {
    problemLog.record(problem, error)
    ImportFailure.CouldNotSave
  }

private suspend fun readClosingOnCancel(read: () -> CardFileRead): CardFileRead {
  var fileRead: CardFileRead? = null
  try {
    return withContext(Dispatchers.IO) { read().also { fileRead = it } }
  } catch (cancelled: CancellationException) {
    (fileRead as? CardFileRead.Card)?.card?.close()
    throw cancelled
  }
}

private class ReadableMatch(val summary: CharacterSummary, val keptLorebook: FileLorebook?)

internal sealed interface ImportDecision {
  data object New : ImportDecision

  data object Copy : ImportDecision

  data object UpdateMatch : ImportDecision

  data object LeaveOut : ImportDecision
}

private class PickAnswers(private val question: AlreadyInLibraryQuestion) {
  private var standing: AlreadyInLibraryChoice? = null

  suspend fun choiceFor(alreadyInLibrary: AlreadyInLibrary): AlreadyInLibraryChoice =
    standing ?: question.ask(alreadyInLibrary).let { answer ->
      if (answer.forTheRestOfThePick) standing = answer.choice
      answer.choice
    }
}
