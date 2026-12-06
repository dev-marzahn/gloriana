package dev.marzahn.gloriana.logic.summary.storage

import dev.marzahn.gloriana.logic.storage.ChatSnippetRemoval
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.summary.SummaryWarnings
import kotlin.uuid.Uuid

internal class ChatSnippetRemovals(
  private val dao: SnippetDao,
  private val clock: UpdatedAtClock,
  private val warnings: SummaryWarnings,
) : ChatSnippetRemoval {
  override suspend fun inDeleteOfChat(chatId: Uuid) {
    dao.tombstoneOfChat(chatId, clock.now())
    dao.deleteOfChat(chatId)
    warnings.clear(chatId)
  }
}
