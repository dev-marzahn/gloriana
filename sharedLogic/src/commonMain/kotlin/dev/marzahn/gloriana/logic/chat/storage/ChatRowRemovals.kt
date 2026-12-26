package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.ChatLinkedRemovals
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal class ChatRowRemovals(
  private val chats: ChatDao,
  private val dao: ChatRemovalDao,
  private val linked: ChatLinkedRemovals,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
) {
  suspend fun remove(chatId: Uuid): Boolean = chats.exists(chatId).also { if (it) removeExisting(chatId) }

  private suspend fun removeExisting(chatId: Uuid) {
    linked.inDeleteOfChat(chatId)
    val now = clock.now()
    dao.tombstoneSwipesOf(chatId, now)
    dao.tombstoneMessagesOf(chatId, now)
    dao.tombstoneCharactersOf(chatId, now)
    dao.tombstoneChat(chatId, now)
    dao.deleteDraftsOf(chatId)
    dao.deleteSwipesOf(chatId)
    dao.deleteMessagesOf(chatId)
    faults.reached(ChatWritePoint.DeleteMessagesRemoved)
    dao.deleteCharactersOf(chatId)
    dao.delete(chatId)
  }
}
