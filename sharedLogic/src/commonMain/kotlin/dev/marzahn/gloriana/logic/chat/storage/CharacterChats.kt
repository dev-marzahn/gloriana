package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.storage.ChatsWithCharacter
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal class CharacterChats(
  private val dao: ChatReferenceDao,
  private val removals: ChatRemovals,
  private val clock: UpdatedAtClock,
) : ChatsWithCharacter {
  override suspend fun ids(characterId: Uuid): Set<Uuid> = dao.chatsWithCharacter(characterId).toSet()

  override suspend fun delete(chatIds: Set<Uuid>): Set<Uuid> = chatIds.filterTo(HashSet()) { removals.rowsRemoved(it) }

  override suspend fun keepWithout(characterId: Uuid) {
    val now = clock.now()
    dao.touchChatsWith(characterId, now)
    dao.tombstonePlacesOf(characterId, now)
    dao.removeFromChats(characterId)
    dao.clearSpeaker(characterId, now)
  }
}
