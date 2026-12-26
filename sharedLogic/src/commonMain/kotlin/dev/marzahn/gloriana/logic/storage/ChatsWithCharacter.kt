package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

interface ChatsWithCharacter {
  suspend fun ids(characterId: Uuid): Set<Uuid>

  suspend fun delete(chatIds: Set<Uuid>): Set<Uuid>

  suspend fun keepWithout(characterId: Uuid)

  suspend fun removeLogsOf(chatIds: Set<Uuid>)
}
