package dev.marzahn.gloriana.logic.characters.storage

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterAsset
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.StoredCard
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

internal enum class CharacterEdit { Edited, Gone, Unreadable }

internal class CharacterWrites(
  private val database: GlorianaDatabase,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
  private val chats: ChatsWithCharacter,
  private val faults: Faults,
) {
  private val characters = database.characterDao()
  private val children = CharacterChildRows(database.characterChildDao(), ids, tombstones)

  suspend fun insert(content: CharacterContent): Uuid = insertNew { content }

  suspend fun insertNew(content: (now: Long) -> CharacterContent): Uuid = database.writeTransaction {
    insertAt(clock.now(), content)
  }

  suspend fun edit(id: Uuid, edited: (StoredCard, now: Long) -> CharacterRowContent): CharacterEdit =
    database.writeTransaction {
      val previous = characters.rows(id)
      val stored = previous?.storedCard()
      when {
        previous == null -> CharacterEdit.Gone
        stored == null -> CharacterEdit.Unreadable
        else -> {
          val now = clock.now()
          rewrite(previous, stored.character, edited(stored, now), now)
          CharacterEdit.Edited
        }
      }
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
      is StoredCharacter.Unreadable, null -> CharacterWrite.Inserted(insertAt(clock.now()) { fresh() })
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
      children.removeAll(previous)
      faults.reached(CharacterWritePoint.DeleteChildrenRemoved)
      characters.delete(id)
      faults.reached(CharacterWritePoint.DeleteRowRemoved)
      tombstones.record(CharactersEntityType, RowKey.Row(id))
    }
    previous != null
  }

  private suspend fun insertAt(now: Long, content: (now: Long) -> CharacterContent): Uuid {
    val id = ids.newId()
    val written = content(now)
    val importedAt = maxOf(now, (characters.latestImportedAt() ?: Long.MIN_VALUE) + 1)
    characters.insert(written.row.toEntity(RowStamp(id, importedAt, updatedAt = now)))
    faults.reached(CharacterWritePoint.InsertRowWritten)
    children.insertGreetings(written.row.fields, id, now)
    children.insertAssets(written.assets, id, now)
    return id
  }

  private suspend fun replace(previous: CharacterRows, content: CharacterContent): CharacterWrite {
    val id = previous.character.id
    val now = clock.now()
    val stamp = RowStamp(id, previous.character.importedAt, clock.updatedAt(previous.character.updatedAt, now))
    children.removeAll(previous)
    faults.reached(CharacterWritePoint.UpdateChildrenRemoved)
    characters.update(content.row.toEntity(stamp))
    faults.reached(CharacterWritePoint.UpdateRowWritten)
    children.insertGreetings(content.row.fields, id, now)
    children.insertAssets(content.assets, id, now)
    return CharacterWrite.Replaced(id)
  }

  private suspend fun rewrite(previous: CharacterRows, before: Character, row: CharacterRowContent, now: Long) {
    val id = previous.character.id
    characters.update(
      row.toEntity(RowStamp(id, previous.character.importedAt, clock.updatedAt(previous.character.updatedAt, now))),
    )
    faults.reached(CharacterWritePoint.EditRowWritten)
    if (greetingsDiffer(before.fields, row.fields)) {
      children.removeGreetings(previous)
      faults.reached(CharacterWritePoint.EditGreetingsRemoved)
      children.insertGreetings(row.fields, id, now)
    }
  }
}

private fun greetingsDiffer(before: CharacterFields, after: CharacterFields) =
  before.alternateGreetings != after.alternateGreetings || before.groupOnlyGreetings != after.groupOnlyGreetings

private class CharacterChildRows(
  private val dao: CharacterChildDao,
  private val ids: IdFactory,
  private val tombstones: Tombstones,
) {
  suspend fun insertGreetings(fields: CharacterFields, id: Uuid, now: Long) =
    dao.insertGreetings(fields.greetingRows(id, updatedAt = now, ids::newId))

  suspend fun insertAssets(assets: List<CharacterAsset>, id: Uuid, now: Long) =
    dao.insertAssets(assets.assetRows(id, updatedAt = now, ids::newId))

  suspend fun removeAll(previous: CharacterRows) {
    removeGreetings(previous)
    dao.deleteAssets(previous.character.id)
    tombstones.record(CharacterAssetsEntityType, *previous.assets.map { RowKey.Row(it.id) }.toTypedArray())
  }

  suspend fun removeGreetings(previous: CharacterRows) {
    dao.deleteGreetings(previous.character.id)
    tombstones.record(CharacterGreetingsEntityType, *previous.greetings.map { RowKey.Row(it.id) }.toTypedArray())
  }
}
