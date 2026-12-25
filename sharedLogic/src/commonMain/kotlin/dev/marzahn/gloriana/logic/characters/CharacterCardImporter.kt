package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetWriteLock
import dev.marzahn.gloriana.logic.files.PickedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

internal class CharacterCardImporter(
  private val matches: CardMatches,
  private val saves: CardSaver,
  private val reader: CardReader,
  private val hold: ImportHold,
  private val assetLock: AssetWriteLock,
  private val cardFiles: CoroutineDispatcher = Dispatchers.IO,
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
    return when (val read = item.readClosingOnCancel(cardFiles)) {
      is CardFileRead.Failed -> FileImportResult.Failed(read.reason)
      is CardFileRead.Card -> read.card.use { card ->
        val question = matches.matchFor(card, item.name, filesLeft)
        val decision = if (question == null) {
          ImportDecision.New
        } else {
          when (answers.choiceFor(question)) {
            AlreadyInLibraryChoice.Copy -> ImportDecision.Copy
            AlreadyInLibraryChoice.Update -> ImportDecision.UpdateMatch
            AlreadyInLibraryChoice.Cancel -> ImportDecision.LeaveOut
          }
        }
        saves.save(card, decision, folderId)
      }
    }
  }
}

private class CardImportEntry(val name: String, private val read: () -> CardFileRead) {
  suspend fun readClosingOnCancel(cardFiles: CoroutineDispatcher): CardFileRead {
    var fileRead: CardFileRead? = null
    try {
      return withContext(cardFiles) { read().also { fileRead = it } }
    } catch (cancelled: CancellationException) {
      (fileRead as? CardFileRead.Card)?.card?.close()
      throw cancelled
    }
  }
}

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
