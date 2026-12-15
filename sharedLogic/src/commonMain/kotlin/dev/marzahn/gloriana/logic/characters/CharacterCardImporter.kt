package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.AssetWriteLock
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.storage.CharacterDao
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrite
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.characters.storage.keptLorebook
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.characters.storage.stored
import dev.marzahn.gloriana.logic.characters.storage.toSummary
import dev.marzahn.gloriana.logic.files.PickedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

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
  ): List<FileImportResult> = importAll(
    items = files.map { file -> CardImportEntry(file.name) { reader.read(file) } },
    alreadyInLibrary = alreadyInLibrary,
    listener = listener,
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
  ): List<FileImportResult> = assetLock.whileImporting {
    items.indices.forEach { listener.onStatus(it, FileImportStatus.Waiting) }
    val answers = PickAnswers(alreadyInLibrary)
    items.mapIndexed { index, item ->
      listener.onStatus(index, FileImportStatus.Importing)
      val result = importOne(item, filesLeft = items.size - index - 1, answers)
      listener.onStatus(index, FileImportStatus.Done(result))
      result
    }
  }

  private suspend fun importOne(item: CardImportEntry, filesLeft: Int, answers: PickAnswers): FileImportResult {
    hold.awaitRelease(item.name)
    return when (val read = readClosingOnCancel(item.read)) {
      is CardFileRead.Failed -> FileImportResult.Failed(read.reason)
      is CardFileRead.Card -> read.card.use { card -> write(card, decide(card, item.name, filesLeft, answers)) }
    }
  }

  private suspend fun decide(
    card: ImportedCard,
    fileName: String,
    filesLeft: Int,
    answers: PickAnswers,
  ): ImportDecision {
    val match = readableMatch(card.parsed.fields) ?: return ImportDecision.New
    val question = AlreadyInLibrary(
      fileName,
      match.summary,
      filesLeft,
      lorebooks = cardLorebooks.onUpdate(match.summary.id, kept = match.keptLorebook, fromFile = card.lorebook),
      fileHoldsNoFiles = card is ImportedCard.JsonOnly,
    )
    return when (answers.choiceFor(question)) {
      AlreadyInLibraryChoice.Copy -> ImportDecision.Copy
      AlreadyInLibraryChoice.Update -> ImportDecision.UpdateMatch
      AlreadyInLibraryChoice.Cancel -> ImportDecision.LeaveOut
    }
  }

  private suspend fun readableMatch(fields: CharacterFields): ReadableMatch? {
    val summary = dao.lastImportedMatch(matchKey(fields.name), matchKey(fields.creator))?.toSummary()
    val rows = summary?.let { dao.rows(it.id) }
    val stored = rows?.stored()
    return if (summary != null && stored is StoredCharacter.Readable) {
      ReadableMatch(summary, rows.keptLorebook()?.lorebook)
    } else {
      null
    }
  }

  private suspend fun write(card: ImportedCard, decision: ImportDecision): FileImportResult = when (decision) {
    ImportDecision.LeaveOut -> FileImportResult.LeftOut
    ImportDecision.New -> saving(card) { FileImportResult.Imported(writes.insert(card.newCharacter()), copied = false) }
    ImportDecision.Copy -> saving(card) { FileImportResult.Imported(writes.insert(card.newCharacter()), copied = true) }
    ImportDecision.UpdateMatch -> saving(card) {
      when (val written = writes.replaceMatchOrInsert(card.parsed.fields, card::replacing, card::newCharacter)) {
        is CharacterWrite.Inserted -> FileImportResult.Imported(written.id, copied = false)
        is CharacterWrite.Replaced -> FileImportResult.Updated(written.id)
      }
    }
  }

  private suspend fun saving(card: ImportedCard, write: suspend () -> FileImportResult): FileImportResult =
    failingAs({ error ->
      val failure = if (error.isStorageFull()) {
        ImportFailure.StorageFull
      } else {
        problemLog.record("character import save failed", error)
        ImportFailure.CouldNotSave
      }
      FileImportResult.Failed(failure)
    }) {
      withContext(Dispatchers.IO) { card.commit() }
      write()
    }
}

private class CardImportEntry(val name: String, val read: () -> CardFileRead)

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
