package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.storage.CoveredMessageSnapshot
import dev.marzahn.gloriana.logic.storage.SummaryChatMessages
import kotlin.uuid.Uuid

internal class ChatSummaryMessages(private val dao: ChatDao) : SummaryChatMessages {
  override suspend fun inRange(chatId: Uuid, firstPosition: Long, lastPosition: Long): List<CoveredMessageSnapshot> =
    dao.coveredMessagesInRange(chatId, firstPosition, lastPosition)
}
