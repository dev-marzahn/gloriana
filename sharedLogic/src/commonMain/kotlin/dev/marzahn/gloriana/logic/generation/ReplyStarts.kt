package dev.marzahn.gloriana.logic.generation

import kotlin.uuid.Uuid

interface ReplyStarts {
  suspend fun send(chatId: Uuid, text: String): ReplyStartResult

  suspend fun retry(chatId: Uuid): ReplyStartResult
}
