package dev.marzahn.gloriana.logic.generation

import kotlin.uuid.Uuid

interface ReplyRequests {
  suspend fun send(chatId: Uuid, text: String): ReplyStartResult

  suspend fun retry(chatId: Uuid): ReplyStartResult

  suspend fun swipe(chatId: Uuid, messageId: Uuid): ReplyStartResult

  suspend fun continueMessage(chatId: Uuid, messageId: Uuid): ReplyStartResult

  fun stop(chatId: Uuid)
}
