package dev.marzahn.gloriana.logic.lorebook.file

import dev.marzahn.gloriana.logic.characters.CardLorebookStore
import dev.marzahn.gloriana.logic.characters.FileLorebook
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.LorebooksOnUpdate
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.lorebook.storage.AttachedLorebook
import dev.marzahn.gloriana.logic.lorebook.storage.AttachmentWrites
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentDao
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookDao
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.readTransaction
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

internal class CardLorebookFiles(
  private val database: GlorianaDatabase,
  private val lorebooks: LorebookDao,
  private val attachments: LorebookAttachmentDao,
  private val writes: LorebookWrites,
  private val attachmentWrites: AttachmentWrites,
  private val characters: CharacterLookup,
  private val ids: IdFactory,
) : CardLorebookStore {
  override suspend fun onUpdate(characterId: Uuid, kept: FileLorebook?, fromFile: FileLorebook?): LorebooksOnUpdate =
    database.readTransaction {
      val attached = listOfNotNull(kept?.name) + attachments.attachedNewestFirst(characterId).map { it.name }
      val match = fromFile?.let { file -> attached.firstOrNull { sameName(it, file.name) } }
      when {
        fromFile == null -> if (attached.isEmpty()) LorebooksOnUpdate.NoneInvolved else LorebooksOnUpdate.StayAttached
        match != null -> LorebooksOnUpdate.FileRefreshes(match)
        attached.isEmpty() -> LorebooksOnUpdate.FileAttached
        else -> LorebooksOnUpdate.FileAttachedBeside
      }
    }

  override suspend fun attachFromFile(characterId: Uuid, fromFile: FileLorebook) {
    val fresh = CharacterBook.read(fromFile.book, fromFile.characterName, ids, characters.fileNames())
    val match = matching(attachments.attachedNewestFirst(characterId), fromFile)
      ?.let { lorebooks.rows(it.id)?.toLorebook() }
    val written = match?.withEntriesOf(fresh) ?: fresh
    val saved = if (match == null) writes.insert(written, folderId = null) else writes.update(written)
    check(saved is LorebookSaveResult.Saved) { "The file's Lorebook was not saved: $saved" }
    check(attachmentWrites.attachBroughtByFile(written.id, characterId)) { "The Character is gone" }
  }

  override suspend fun cardBook(characterId: Uuid): JsonObject? = database.readTransaction {
    attachments.cardLorebook(characterId)
      ?.let { lorebooks.rows(it)?.toLorebook() }
      ?.let { CharacterBook.write(it, characters.fileNames()) }
  }

  private fun matching(attached: List<AttachedLorebook>, fromFile: FileLorebook): AttachedLorebook? =
    attached.firstOrNull { sameName(it.name, fromFile.name) }
}

private val FileLorebook.name get() = CharacterBook.nameOf(book, characterName)

private fun sameName(one: String, other: String) = matchKey(one) == matchKey(other)

private fun Lorebook.withEntriesOf(file: Lorebook) = copy(
  entries = file.entries.mapIndexed { index, entry -> entry.copy(id = entries.getOrNull(index)?.id ?: entry.id) },
  extra = JsonObject(extra - FileExtras.CardBook.key + file.extra),
)
