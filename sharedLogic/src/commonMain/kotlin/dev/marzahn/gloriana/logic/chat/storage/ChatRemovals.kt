package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.MessageRegexErrors
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.ChatRegexSetRemoval
import dev.marzahn.gloriana.logic.storage.ChatSnippetRemoval
import dev.marzahn.gloriana.logic.storage.ChatVariableRemoval
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.LogsOfChats
import dev.marzahn.gloriana.logic.storage.LorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.RenderingStateRemoval
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class ChatRemovals(
  private val database: GlorianaDatabase,
  private val chats: ChatDao,
  private val dao: ChatRemovalDao,
  private val lorebooks: LorebookLinkRemoval,
  private val regexSets: ChatRegexSetRemoval,
  private val variables: ChatVariableRemoval,
  private val snippets: ChatSnippetRemoval,
  private val rendering: RenderingStateRemoval,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
  private val logs: LogsOfChats,
  private val regexErrors: MessageRegexErrors,
) {
  suspend fun delete(chatId: Uuid): Boolean {
    val found = database.writeTransaction { rowsRemoved(chatId) }
    if (found) {
      faults.reached(ChatWritePoint.DeleteCommitted)
      logs.removeOf(setOf(chatId))
      regexErrors.clearChat(chatId)
    }
    return found
  }

  suspend fun rowsRemoved(chatId: Uuid): Boolean = chats.exists(chatId).also { if (it) remove(chatId) }

  private suspend fun remove(chatId: Uuid) {
    lorebooks.inDeleteOfChat(chatId)
    regexSets.inDeleteOfChat(chatId)
    variables.inDeleteOfChat(chatId)
    snippets.inDeleteOfChat(chatId)
    rendering.inDeleteOfChat(chatId)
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
