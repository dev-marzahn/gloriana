package dev.marzahn.gloriana.logic.characters.storage

import dev.marzahn.gloriana.logic.characters.CardLorebookStore
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterAsset
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.characters.FileLorebook
import dev.marzahn.gloriana.logic.characters.StoredCard
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.characters.card.CardJsonReader
import dev.marzahn.gloriana.logic.characters.card.CardShape
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.folders.storage.hasFolder
import dev.marzahn.gloriana.logic.json.decodedOrNull
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.storage.ChatsWithCharacter
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.LogsOfChats
import dev.marzahn.gloriana.logic.storage.LorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.SaveStep
import dev.marzahn.gloriana.logic.storage.StoredJson
import dev.marzahn.gloriana.logic.storage.TagLinkStore
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

internal sealed interface CharacterWrite {
  val id: Uuid

  data class Inserted(override val id: Uuid) : CharacterWrite

  data class Replaced(override val id: Uuid) : CharacterWrite
}

internal enum class CharacterEdit { Edited, Gone, Unreadable }

internal class CharacterWrites(
  private val database: GlorianaDatabase,
  characterChildren: CharacterChildDao,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
  private val chats: ChatsWithCharacter,
  private val lorebooks: LorebookLinkRemoval,
  private val faults: Faults,
  private val logs: LogsOfChats,
  private val cardLorebooks: CardLorebookStore,
  private val tags: TagLinkStore,
) {
  private val characters = database.characterDao()
  private val children = CharacterChildRows(characterChildren, ids, tombstones)
  private val keptLorebooks = KeptLorebookRows(characters, clock, cardLorebooks)

  suspend fun insert(content: CharacterContent): Uuid = insertNew(ids.newId()) { content }

  suspend fun insertNew(
    id: Uuid,
    links: SaveStep = SaveStep.None,
    content: (now: Long) -> CharacterContent,
  ): Uuid = database.writeTransaction {
    insertAt(id, clock.now(), content).also { links.inSaveOf(it) }
  }

  suspend fun edit(
    id: Uuid,
    links: SaveStep = SaveStep.None,
    edited: (StoredCard, now: Long) -> CharacterEditContent,
  ): CharacterEdit =
    database.writeTransaction {
      val previous = characters.rows(id)?.let { keptLorebooks.attaching(it) }
      val stored = previous?.storedCard(tags.tagNamesOf(LibraryItemKind.Character, id))
      when {
        previous == null -> CharacterEdit.Gone
        stored == null -> CharacterEdit.Unreadable
        else -> {
          val now = clock.now()
          rewrite(previous, stored.character, edited(stored, now), now)
          links.inSaveOf(id)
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
    val previous = match?.let { characters.rows(it.id) }?.let { keptLorebooks.attaching(it) }
    val stored = previous?.let { it.stored(tags.tagNamesOf(LibraryItemKind.Character, it.character.id)) }
    when (stored) {
      is StoredCharacter.Readable -> replace(previous, replacement(stored.character))
      is StoredCharacter.Unreadable, null -> CharacterWrite.Inserted(insertAt(ids.newId(), clock.now()) { fresh() })
    }
  }

  suspend fun delete(id: Uuid, chatsToDelete: Set<Uuid>): Boolean {
    val deletedChats = database.writeTransaction { characters.rows(id)?.let { chatsDeletedWith(it, chatsToDelete) } }
    deletedChats?.let {
      faults.reached(CharacterWritePoint.DeleteCommitted)
      logs.removeOf(it)
    }
    return deletedChats != null
  }

  private suspend fun chatsDeletedWith(previous: CharacterRows, chatsToDelete: Set<Uuid>): Set<Uuid> {
    val id = previous.character.id
    val deletedChats = chats.delete(chatsToDelete)
    chats.keepWithout(id)
    lorebooks.inDeleteOfCharacter(id)
    tags.inDeleteOfItem(LibraryItemKind.Character, id)
    children.removeAll(previous)
    faults.reached(CharacterWritePoint.DeleteChildrenRemoved)
    characters.delete(id)
    faults.reached(CharacterWritePoint.DeleteRowRemoved)
    tombstones.record(CharactersEntityType, RowKey.Row(id))
    return deletedChats
  }

  private suspend fun insertAt(id: Uuid, now: Long, content: (now: Long) -> CharacterContent): Uuid {
    val written = content(now)
    val folderId = written.folderId?.takeIf { database.folderDao().hasFolder(LibraryItemKind.Character, it) }
    val importedAt = maxOf(now, (characters.latestImportedAt() ?: Long.MIN_VALUE) + 1)
    characters.insert(written.row.toEntity(RowStamp(id, importedAt, updatedAt = now, folderId = folderId)))
    faults.reached(CharacterWritePoint.InsertRowWritten)
    children.insertGreetings(written.row.fields, id, now)
    children.insertAssets(written.assets, id, now)
    tags.replaceForItem(LibraryItemKind.Character, id, written.tags)
    written.lorebook?.let { cardLorebooks.attachFromFile(id, it) }
    return id
  }

  private suspend fun replace(previous: CharacterRows, content: CharacterContent): CharacterWrite {
    val id = previous.character.id
    val now = clock.now()
    children.removeAll(previous)
    faults.reached(CharacterWritePoint.UpdateChildrenRemoved)
    characters.update(content.row.toEntity(previous.character.restamped(now)))
    faults.reached(CharacterWritePoint.UpdateRowWritten)
    children.insertGreetings(content.row.fields, id, now)
    children.insertAssets(content.assets, id, now)
    tags.replaceForItem(LibraryItemKind.Character, id, content.tags)
    content.lorebook?.let { cardLorebooks.attachFromFile(id, it) }
    return CharacterWrite.Replaced(id)
  }

  suspend fun attachKeptLorebook(id: Uuid) {
    database.writeTransaction { characters.rows(id)?.let { keptLorebooks.attaching(it) } }
  }

  private suspend fun rewrite(
    previous: CharacterRows,
    before: Character,
    edited: CharacterEditContent,
    now: Long,
  ) {
    val id = previous.character.id
    val row = edited.row
    characters.update(row.toEntity(previous.character.restamped(now)))
    faults.reached(CharacterWritePoint.EditRowWritten)
    if (greetingsDiffer(before.fields, row.fields)) {
      children.removeGreetings(previous)
      faults.reached(CharacterWritePoint.EditGreetingsRemoved)
      children.insertGreetings(row.fields, id, now)
    }
    when (val tagsEdit = edited.tags) {
      TagsEdit.Keep -> Unit
      is TagsEdit.Replace -> tags.replaceForItem(LibraryItemKind.Character, id, tagsEdit.names)
    }
  }

  private fun CharacterEntity.restamped(now: Long) =
    RowStamp(id, importedAt, clock.updatedAt(updatedAt, now), cardLorebookNone, folderId, favourite, tagsText)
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

private class KeptLorebookRows(
  private val characters: CharacterDao,
  private val clock: UpdatedAtClock,
  private val cardLorebooks: CardLorebookStore,
) {
  suspend fun attaching(previous: CharacterRows): CharacterRows {
    val kept = previous.keptLorebook() ?: return previous
    val character = previous.character.copy(
      keptFields = StoredJson.encodeToString(CardJsonReader.keptFields(kept.cardWithout)),
      cardJson = StoredJson.encodeToString(kept.cardWithout),
      updatedAt = clock.updatedAt(previous.character.updatedAt, clock.now()),
    )
    characters.update(character)
    cardLorebooks.attachFromFile(character.id, kept.lorebook)
    return previous.copy(character = character)
  }
}

internal class KeptLorebook(val lorebook: FileLorebook, val cardWithout: JsonObject)

internal fun CharacterRows.keptLorebook(): KeptLorebook? {
  val verbatim = if (isReadable()) StoredJson.decodedOrNull<JsonObject>(character.cardJson) else null
  val card = verbatim?.let(CardShape::of) ?: return null
  return card.embeddedLorebook?.let { book ->
    KeptLorebook(FileLorebook(book, character.name), card.rootWithoutEmbeddedLorebook)
  }
}
