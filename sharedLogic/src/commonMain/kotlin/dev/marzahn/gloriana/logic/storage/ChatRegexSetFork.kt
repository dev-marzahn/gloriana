package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

fun interface ChatRegexSetFork {
  suspend fun inForkOfChat(sourceChatId: Uuid, targetChatId: Uuid, now: Long)
}
