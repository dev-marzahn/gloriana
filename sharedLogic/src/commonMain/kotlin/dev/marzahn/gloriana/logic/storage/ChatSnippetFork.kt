package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

fun interface ChatSnippetFork {
  suspend fun inForkOfChat(sourceChatId: Uuid, targetChatId: Uuid, cutoffPosition: Long, now: Long)
}
