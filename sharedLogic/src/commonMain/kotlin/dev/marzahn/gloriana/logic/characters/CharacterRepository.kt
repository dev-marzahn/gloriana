package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.AssetWriteLock
import dev.marzahn.gloriana.logic.characters.storage.CharacterDao
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.characters.storage.stored
import dev.marzahn.gloriana.logic.characters.storage.storedCard
import dev.marzahn.gloriana.logic.characters.storage.toSummary
import dev.marzahn.gloriana.logic.files.ExportDestination
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.files.PickedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

class CharacterRepository internal constructor(
  private val dao: CharacterDao,
  private val writes: CharacterWrites,
  reader: CardReader,
  private val writer: CardWriter,
  hold: ImportHold,
  assetLock: AssetWriteLock,
  private val cardLorebooks: CardLorebookStore,
  private val problemLog: ProblemLog,
) {
  private val importer = CharacterCardImporter(dao, writes, reader, hold, assetLock, cardLorebooks, problemLog)

  fun characters(): Flow<List<CharacterSummary>> = dao.summaries().map { rows -> rows.map { it.toSummary() } }

  fun storedCharacter(id: Uuid): Flow<StoredCharacter?> = dao.observeRows(id).map { it?.stored() }

  suspend fun import(
    files: List<PickedFile>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    listener: ImportStatusListener = ImportStatusListener { _, _ -> },
  ): List<FileImportResult> = importer.importFiles(files, alreadyInLibrary, listener)

  internal suspend fun importCards(
    cards: List<CardJsonWithAvatar>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    listener: ImportStatusListener = ImportStatusListener { _, _ -> },
  ): List<FileImportResult> = importer.importCards(cards, alreadyInLibrary, listener)

  suspend fun export(id: Uuid, format: CardFormat, destination: ExportDestination): ExportResult {
    val rows = dao.rows(id) ?: return ExportResult.CharacterGone
    return rows.storedCard()
      ?.let { card -> written(card, cardLorebooks.cardBook(id), format, destination) }
      ?: ExportResult.NotSaved(ExportProblem.StoredCardUnreadable)
  }

  private suspend fun written(card: StoredCard, lorebook: JsonObject?, format: CardFormat, to: ExportDestination) =
    withContext(Dispatchers.IO) { writer.write(card, lorebook, format, to) }

  internal suspend fun delete(id: Uuid, chatsToDelete: Set<Uuid>): DeleteResult =
    failingAs({ error ->
      problemLog.record("character delete failed", error)
      DeleteResult.Failed
    }) {
      if (writes.delete(id, chatsToDelete)) DeleteResult.Deleted else DeleteResult.Gone
    }
}
