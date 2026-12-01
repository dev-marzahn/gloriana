package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

fun interface ChatVariableRemoval {
  suspend fun inDeleteOfChat(chatId: Uuid)
}
