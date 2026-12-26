package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.MessageRegexErrors
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.LogsOfChats
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class ChatRemovals(
  private val database: GlorianaDatabase,
  private val rows: ChatRowRemovals,
  private val faults: Faults,
  private val logs: LogsOfChats,
  private val regexErrors: MessageRegexErrors,
) {
  suspend fun delete(chatId: Uuid): Boolean {
    val found = database.writeTransaction { rows.remove(chatId) }
    if (found) {
      faults.reached(ChatWritePoint.DeleteCommitted)
      logs.removeOf(setOf(chatId))
      regexErrors.clearChat(chatId)
    }
    return found
  }
}
