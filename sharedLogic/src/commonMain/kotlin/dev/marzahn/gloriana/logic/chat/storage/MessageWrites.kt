package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageEditTransform
import dev.marzahn.gloriana.logic.chat.MessageRegexErrors
import dev.marzahn.gloriana.logic.chat.RecallResult
import dev.marzahn.gloriana.logic.chat.RecallUndo
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.KEYS_PER_QUERY
import dev.marzahn.gloriana.logic.storage.MessageSnippetChanges
import dev.marzahn.gloriana.logic.storage.RenderingStateRemoval
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class MessageWrites(
  private val database: GlorianaDatabase,
  private val dao: ChatDao,
  private val snippets: MessageSnippetChanges,
  private val rendering: RenderingStateRemoval,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
  private val editTransform: MessageEditTransform,
  private val regexErrors: MessageRegexErrors,
) {
  suspend fun edit(messageId: Uuid, text: String): MessageActionResult {
    val target = dao.messagePosition(messageId) ?: return MessageActionResult.Gone
    val depth = if (target.hidden) null else dao.visibleMessagesAfter(target.chatId, target.position)
    val rewritten = editTransform.transform(target.chatId, target.role, depth, text)
    val result = database.writeTransaction {
      unlessBeingWritten(listOf(listOf(messageId))) {
        val message = dao.messagePosition(messageId) ?: return@unlessBeingWritten MessageActionResult.Gone
        val changedRows = dao.setShownText(messageId, rewritten.text, clock.now())
        if (changedRows > 0) snippets.onMessagesChanged(message.chatId, listOf(message.position))
        faults.reached(ChatWritePoint.MessageEdited)
        doneIf(changedRows > 0)
      }
    }
    if (result == MessageActionResult.Done) regexErrors.record(target.chatId, messageId, rewritten.errors)
    return result
  }

  suspend fun showSwipe(messageId: Uuid, swipeIndex: Int): MessageActionResult {
    val result = database.writeTransaction {
      unlessBeingWritten(listOf(listOf(messageId))) {
        val message = dao.messagePosition(messageId) ?: return@unlessBeingWritten MessageActionResult.Gone
        val changedRows = dao.showSwipe(messageId, swipeIndex, clock.now())
        if (changedRows > 0 && message.shownSwipe != swipeIndex) {
          snippets.onMessagesChanged(message.chatId, listOf(message.position))
        }
        faults.reached(ChatWritePoint.SwipeShown)
        doneIf(changedRows > 0)
      }
    }
    if (result == MessageActionResult.Done) regexErrors.clear(listOf(messageId))
    return result
  }

  suspend fun setHidden(chatId: Uuid, messageIds: Set<Uuid>, hidden: Boolean): MessageActionResult =
    selection(chatId, messageIds) { chunks ->
      unlessBeingWritten(chunks) {
        val now = clock.now()
        val changedPositions = chunks.flatMap { chunk -> dao.positionsWithHidden(chunk, !hidden) }
        chunks.forEach { chunk -> dao.setHidden(chunk, hidden, now) }
        if (changedPositions.isNotEmpty()) snippets.onMessagesChanged(chatId, changedPositions)
        faults.reached(ChatWritePoint.HiddenWritten)
        MessageActionResult.Done
      }
    }

  suspend fun delete(chatId: Uuid, messageIds: Set<Uuid>): MessageActionResult {
    val result = selection(chatId, messageIds) { chunks ->
      val positions = chunks.flatMap { chunk -> dao.positionsOf(chunk) }
      snippets.onMessagesChanged(chatId, positions)
      rendering.inDeleteOfMessages(messageIds.toList())
      remove(chunks)
      MessageActionResult.Done
    }
    if (result == MessageActionResult.Done) regexErrors.clear(messageIds)
    return result
  }

  suspend fun recall(chatId: Uuid, messageId: Uuid): RecallResult {
    val result = database.writeTransaction {
      val recalled = dao.messageAndLater(messageId)
      if (recalled.firstOrNull()?.message?.chatId != chatId) return@writeTransaction RecallResult.Gone
      val recalledFrom = recalled.first().message.position
      val lastLeft = dao.lastMessageBefore(chatId, recalledFrom)
      val recalledSnippets = snippets.onRecall(chatId, recalledFrom, lastLeft?.position)
      val recalledIds = recalled.map { it.message.id }
      val recalledRendering = rendering.inRecallOfMessages(recalledIds)
      remove(recalledIds.chunked(KEYS_PER_QUERY))
      RecallResult.Recalled(RecallUndo(recalled, lastLeft?.id, recalledSnippets, recalledRendering))
    }
    if (result is RecallResult.Recalled) regexErrors.clear(result.undo.recalled.map { it.message.id })
    return result
  }

  suspend fun restore(undo: RecallUndo): MessageActionResult = database.writeTransaction {
    val chatId = undo.recalled.first().message.chatId
    val unchanged = dao.exists(chatId) && dao.lastMessage(chatId)?.id == undo.lastLeft
    if (unchanged) {
      undo.recalledSnippets.restore()
      putBack(undo.recalled.filter { it.swipes.isNotEmpty() }, dao.charactersOf(chatId).toSet())
      undo.recalledRendering.restore()
    }
    doneIf(unchanged)
  }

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

  private suspend fun remove(chunks: List<List<Uuid>>) {
    val now = clock.now()
    chunks.forEach { chunk ->
      dao.tombstoneSwipesOf(chunk, now)
      dao.tombstone(chunk, now)
      dao.deleteDraftsOf(chunk)
      dao.deleteSwipesOf(chunk)
      faults.reached(ChatWritePoint.MessageSwipesRemoved)
      dao.delete(chunk)
    }
  }

  private suspend fun putBack(rows: List<MessageWithSwipes>, characters: Set<Uuid>) {
    val now = clock.now()
    val messages = rows.map { row ->
      val speaker = row.message.speakingCharacterId?.takeIf { it in characters }
      row.message.copy(speakingCharacterId = speaker, updatedAt = now)
    }
    val swipes = rows.flatMap { row -> row.swipes.map { it.copy(updatedAt = now) } }
    dao.insertMessages(messages)
    faults.reached(ChatWritePoint.RecalledMessagesWritten)
    dao.insertSwipes(swipes)
    dropTombstones(MessagesEntityType, messages.map { it.id })
    dropTombstones(SwipesEntityType, swipes.map { it.id })
  }

  private suspend fun dropTombstones(entityType: EntityType, ids: List<Uuid>) {
    val tombstones = database.tombstoneDao()
    ids.map(RowKey::Row).chunked(KEYS_PER_QUERY).forEach { chunk -> tombstones.drop(entityType.name, chunk) }
  }
}

private fun doneIf(found: Boolean) = if (found) MessageActionResult.Done else MessageActionResult.Gone
