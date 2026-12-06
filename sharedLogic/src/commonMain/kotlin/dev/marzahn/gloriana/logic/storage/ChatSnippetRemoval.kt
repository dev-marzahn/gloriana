package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

fun interface ChatSnippetRemoval {
  suspend fun inDeleteOfChat(chatId: Uuid)
}
