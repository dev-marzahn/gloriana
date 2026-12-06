package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

interface MessageSnippetChanges {
  suspend fun onMessagesChanged(chatId: Uuid, positions: List<Long>)

  suspend fun onRecall(chatId: Uuid, recalledFrom: Long, lastLeftPosition: Long?): RecalledSnippetsUndo
}

fun interface RecalledSnippetsUndo {
  suspend fun restore()
}
