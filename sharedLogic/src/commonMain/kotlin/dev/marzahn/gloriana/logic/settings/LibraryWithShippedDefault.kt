package dev.marzahn.gloriana.logic.settings

import kotlin.uuid.Uuid

interface LibraryWithShippedDefault {
  suspend fun idsInListOrder(): List<Uuid>

  suspend fun chatsOnDelete(id: Uuid): ChatsOnDelete

  suspend fun makeDefault(id: Uuid): MakeDefaultResult

  suspend fun delete(id: Uuid): DefaultedDeleteResult
}
