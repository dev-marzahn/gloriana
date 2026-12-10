package dev.marzahn.gloriana.logic.rendering.storage

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class ChatScriptsAllowed internal constructor(
  private val database: GlorianaDatabase,
  private val dao: RenderingStorageDao,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
) {
  fun observe(chatId: Uuid): Flow<Boolean> = dao.observeChatScriptsAllowed(chatId).map { it?.allowed == true }

  suspend fun isAllowed(chatId: Uuid): Boolean = dao.findChatScriptsAllowed(chatId)?.allowed == true

  suspend fun setAllowed(chatId: Uuid, allowed: Boolean) {
    database.upsertByKey(
      ids = ids,
      clock = clock,
      find = { dao.findChatScriptsAllowed(chatId) },
      build = { id, updatedAt -> ChatScriptsAllowedEntity(id, chatId, allowed, updatedAt) },
      upsert = { dao.upsertChatScriptsAllowed(it) },
    )
  }
}
