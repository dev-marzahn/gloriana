package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

interface RenderingStateRemoval {
  suspend fun inDeleteOfChat(chatId: Uuid)

  suspend fun inDeleteOfMessages(messageIds: List<Uuid>)

  suspend fun inRecallOfMessages(messageIds: List<Uuid>): RecalledRenderingUndo
}

fun interface RecalledRenderingUndo {
  suspend fun restore()
}

fun interface ChatRenderingFork {
  suspend fun inForkOfChat(
    sourceChatId: Uuid,
    newChatId: Uuid,
    messageIds: Map<Uuid, Uuid>,
    now: Long,
  )
}
