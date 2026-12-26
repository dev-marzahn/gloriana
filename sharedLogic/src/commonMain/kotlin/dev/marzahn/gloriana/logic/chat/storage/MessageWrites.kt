package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageEditTransform
import dev.marzahn.gloriana.logic.chat.MessageRegexErrors
import dev.marzahn.gloriana.logic.chat.RecallResult
import dev.marzahn.gloriana.logic.chat.RecallUndo
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.KEYS_PER_QUERY
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class MessageWrites(
  private val database: GlorianaDatabase,
  private val rows: MessageRowChanges,
  private val editTransform: MessageEditTransform,
  private val regexErrors: MessageRegexErrors,
) {
  private val dao = database.chatDao()

  suspend fun edit(messageId: Uuid, text: String): MessageActionResult {
    val target = dao.messagePosition(messageId) ?: return MessageActionResult.Gone
    val depth = if (target.hidden) null else dao.visibleMessagesAfter(target.chatId, target.position)
    val rewritten = editTransform.transform(target.chatId, target.role, depth, text)
    val result = database.writeTransaction {
      unlessBeingWritten(listOf(listOf(messageId))) { rows.edit(messageId, rewritten.text) }
    }
    if (result == MessageActionResult.Done) regexErrors.record(target.chatId, messageId, rewritten.errors)
    return result
  }

  suspend fun showSwipe(messageId: Uuid, swipeIndex: Int): MessageActionResult {
    val result = database.writeTransaction {
      unlessBeingWritten(listOf(listOf(messageId))) { rows.showSwipe(messageId, swipeIndex) }
    }
    if (result == MessageActionResult.Done) regexErrors.clear(listOf(messageId))
    return result
  }

  suspend fun setHidden(chatId: Uuid, messageIds: Set<Uuid>, hidden: Boolean): MessageActionResult =
    selection(chatId, messageIds) { chunks ->
      unlessBeingWritten(chunks) { rows.setHidden(chatId, chunks, hidden) }
    }

  suspend fun delete(chatId: Uuid, messageIds: Set<Uuid>): MessageActionResult {
    val result = selection(chatId, messageIds) { chunks -> rows.delete(chatId, chunks) }
    if (result == MessageActionResult.Done) regexErrors.clear(messageIds)
    return result
  }

  suspend fun recall(chatId: Uuid, messageId: Uuid): RecallResult {
    val result = database.writeTransaction { rows.recall(chatId, messageId) }
    if (result is RecallResult.Recalled) regexErrors.clear(result.undo.recalled.map { it.message.id })
    return result
  }

  suspend fun restore(undo: RecallUndo): MessageActionResult = database.writeTransaction { rows.restore(undo) }

  private suspend fun selection(
    chatId: Uuid,
    messageIds: Set<Uuid>,
    write: suspend (chunks: List<List<Uuid>>) -> MessageActionResult,
  ): MessageActionResult {
    if (messageIds.isEmpty()) return MessageActionResult.Done
    val chunks = messageIds.chunked(KEYS_PER_QUERY)
    return database.writeTransaction {
      val allOfChat = chunks.sumOf { chunk -> dao.countOfChat(chatId, chunk) } == messageIds.size
      if (allOfChat) write(chunks) else MessageActionResult.Gone
    }
  }

  private suspend fun unlessBeingWritten(
    chunks: List<List<Uuid>>,
    write: suspend () -> MessageActionResult,
  ): MessageActionResult {
    val beingWritten = chunks.any { chunk -> dao.anyBeingWritten(chunk) }
    return if (beingWritten) MessageActionResult.BeingWritten else write()
  }
}
