package dev.marzahn.gloriana.logic.characters.storage

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.ChatsWithCharacter
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal sealed interface CharacterWrite {
  val id: Uuid

  data class Inserted(override val id: Uuid) : CharacterWrite

  data class Replaced(override val id: Uuid) : CharacterWrite
}

internal class CharacterWrites(
  private val database: GlorianaDatabase,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
  private val chats: ChatsWithCharacter,
  private val faults: Faults,
) {
  private val characters = database.characterDao()
  private val children = database.characterChildDao()

  suspend fun insert(content: CharacterContent): Uuid = database.writeTransaction {
    val id = ids.newId()
    val now = clock.now()
    val importedAt = maxOf(now, (characters.latestImportedAt() ?: Long.MIN_VALUE) + 1)
    characters.insert(content.toEntity(RowStamp(id, importedAt, updatedAt = now)))
    faults.reached(CharacterWritePoint.InsertRowWritten)
    insertChildren(content, id, now)
    id
  }

  suspend fun replaceMatchOrInsert(
    fields: CharacterFields,
    replacement: (previous: Character) -> CharacterContent,
    fresh: () -> CharacterContent,
  ): CharacterWrite = database.writeTransaction {
    val match = characters.lastImportedMatch(matchKey(fields.name), matchKey(fields.creator))
    val previous = match?.let { characters.rows(it.id) }
    when (val stored = previous?.stored()) {
      is StoredCharacter.Readable -> replace(previous, replacement(stored.character))
      is StoredCharacter.Unreadable, null -> CharacterWrite.Inserted(insert(fresh()))
    }
  }

  suspend fun replacePronouns(id: Uuid, pronouns: Pronouns): Boolean = database.writeTransaction {
    val previousUpdatedAt = characters.updatedAt(id)
    if (previousUpdatedAt != null) {
      with(pronouns.normalised()) {
        characters.updatePronouns(
          id,
          subject,
          objective,
          possessive,
          possessivePronoun,
          reflexive,
          clock.updatedAt(previousUpdatedAt),
        )
      }
      faults.reached(CharacterWritePoint.PronounsRowWritten)
    }
    previousUpdatedAt != null
  }

  suspend fun delete(id: Uuid, chatsToDelete: Set<Uuid>): Boolean = database.writeTransaction {
    val previous = characters.rows(id)
    if (previous != null) {
      chats.delete(chatsToDelete)
      chats.keepWithout(id)
      removeChildren(previous)
      faults.reached(CharacterWritePoint.DeleteChildrenRemoved)
      characters.delete(id)
      faults.reached(CharacterWritePoint.DeleteRowRemoved)
      tombstones.record(CharactersEntityType, RowKey.Row(id))
    }
    previous != null
  }

  private suspend fun replace(previous: CharacterRows, content: CharacterContent): CharacterWrite {
    val id = previous.character.id
    val now = clock.now()
    val stamp = RowStamp(id, previous.character.importedAt, clock.updatedAt(previous.character.updatedAt, now))
    removeChildren(previous)
    faults.reached(CharacterWritePoint.UpdateChildrenRemoved)
    characters.update(content.toEntity(stamp))
    faults.reached(CharacterWritePoint.UpdateRowWritten)
    insertChildren(content, id, now)
    return CharacterWrite.Replaced(id)
  }

  private suspend fun insertChildren(content: CharacterContent, id: Uuid, now: Long) {
    children.insertGreetings(content.greetingRows(id, updatedAt = now, ids::newId))
    children.insertAssets(content.assetRows(id, updatedAt = now, ids::newId))
  }

  private suspend fun removeChildren(previous: CharacterRows) {
    children.deleteGreetings(previous.character.id)
    children.deleteAssets(previous.character.id)
    tombstones.record(CharacterGreetingsEntityType, *previous.greetings.map { RowKey.Row(it.id) }.toTypedArray())
    tombstones.record(CharacterAssetsEntityType, *previous.assets.map { RowKey.Row(it.id) }.toTypedArray())
  }
}
