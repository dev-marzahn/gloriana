package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

fun interface ChatRegexSetRemoval {
  suspend fun inDeleteOfChat(chatId: Uuid)
}
