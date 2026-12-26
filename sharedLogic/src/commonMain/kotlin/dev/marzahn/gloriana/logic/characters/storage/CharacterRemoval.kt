package dev.marzahn.gloriana.logic.characters.storage

import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.ChatsWithCharacter
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.LorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class CharacterRemoval(
  private val database: GlorianaDatabase,
  private val children: CharacterChildRows,
  private val chats: ChatsWithCharacter,
  private val lorebooks: LorebookLinkRemoval,
  private val tombstones: Tombstones,
  private val faults: Faults,
) {
  private val characters = database.characterDao()

  suspend fun delete(id: Uuid, chatsToDelete: Set<Uuid>): Boolean {
    val deletedChats = database.writeTransaction { characters.rows(id)?.let { chatsDeletedWith(it, chatsToDelete) } }
    deletedChats?.let {
      faults.reached(CharacterWritePoint.DeleteCommitted)
      chats.removeLogsOf(it)
    }
    return deletedChats != null
  }

  private suspend fun chatsDeletedWith(previous: CharacterRows, chatsToDelete: Set<Uuid>): Set<Uuid> {
    val id = previous.character.id
    val deletedChats = chats.delete(chatsToDelete)
    chats.keepWithout(id)
    lorebooks.inDeleteOfCharacter(id)
    children.removeAll(previous)
    faults.reached(CharacterWritePoint.DeleteChildrenRemoved)
    characters.delete(id)
    faults.reached(CharacterWritePoint.DeleteRowRemoved)
    tombstones.record(CharactersEntityType, RowKey.Row(id))
    return deletedChats
  }
}
