package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.chat.storage.ChatDao
import kotlin.uuid.Uuid

class ChatLookup internal constructor(private val dao: ChatDao) {
  suspend fun chat(id: Uuid): Chat? = dao.rows(id)?.toChat()

  suspend fun exists(id: Uuid): Boolean = dao.exists(id)
}
