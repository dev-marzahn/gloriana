package dev.marzahn.gloriana.logic.variables.storage

import dev.marzahn.gloriana.logic.storage.ChatVariableRemoval
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal class ChatVariableRemovals(
  private val dao: VariableDao,
  private val clock: UpdatedAtClock,
) : ChatVariableRemoval {
  override suspend fun inDeleteOfChat(chatId: Uuid) {
    dao.tombstoneChatVariablesOf(chatId, clock.now())
    dao.deleteChatVariablesOf(chatId)
  }
}
