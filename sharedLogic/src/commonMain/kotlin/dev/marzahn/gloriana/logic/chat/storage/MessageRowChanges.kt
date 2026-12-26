package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.RecallResult
import dev.marzahn.gloriana.logic.chat.RecallUndo
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.KEYS_PER_QUERY
import dev.marzahn.gloriana.logic.storage.MessageSnippetChanges
import dev.marzahn.gloriana.logic.storage.RenderingStateRemoval
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal class MessageRowChanges(
  private val dao: ChatDao,
  private val snippets: MessageSnippetChanges,
  private val rendering: RenderingStateRemoval,
  private val tombstones: Tombstones,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
) {
  suspend fun edit(messageId: Uuid, text: String): MessageActionResult {
    val message = dao.messagePosition(messageId) ?: return MessageActionResult.Gone
    val changedRows = dao.setShownText(messageId, text, clock.now())
    if (changedRows > 0) snippets.onMessagesChanged(message.chatId, listOf(message.position))
    faults.reached(ChatWritePoint.MessageEdited)
    return doneIf(changedRows > 0)
  }

  suspend fun showSwipe(messageId: Uuid, swipeIndex: Int): MessageActionResult {
    val changedRows = dao.showSwipe(messageId, swipeIndex, clock.now())
    faults.reached(ChatWritePoint.SwipeShown)
    return doneIf(changedRows > 0)
  }

  suspend fun setHidden(chatId: Uuid, chunks: List<List<Uuid>>, hidden: Boolean): MessageActionResult {
    val now = clock.now()
    val changedPositions = chunks.flatMap { chunk -> dao.positionsWithHidden(chunk, !hidden) }
    chunks.forEach { chunk -> dao.setHidden(chunk, hidden, now) }
    if (changedPositions.isNotEmpty()) snippets.onMessagesChanged(chatId, changedPositions)
    faults.reached(ChatWritePoint.HiddenWritten)
    return MessageActionResult.Done
  }

  suspend fun delete(chatId: Uuid, chunks: List<List<Uuid>>): MessageActionResult {
    val positions = chunks.flatMap { chunk -> dao.positionsOf(chunk) }
    snippets.onMessagesChanged(chatId, positions)
    rendering.inDeleteOfMessages(chunks.flatten())
    remove(chunks)
    return MessageActionResult.Done
  }

  suspend fun recall(chatId: Uuid, messageId: Uuid): RecallResult {
    val recalled = dao.messageAndLater(messageId)
    if (recalled.firstOrNull()?.message?.chatId != chatId) return RecallResult.Gone
    val recalledFrom = recalled.first().message.position
    val lastLeft = dao.lastMessageBefore(chatId, recalledFrom)
    val recalledSnippets = snippets.onRecall(chatId, recalledFrom, lastLeft?.position)
    val recalledIds = recalled.map { it.message.id }
    val recalledRendering = rendering.inRecallOfMessages(recalledIds)
    remove(recalledIds.chunked(KEYS_PER_QUERY))
    return RecallResult.Recalled(RecallUndo(recalled, lastLeft?.id, recalledSnippets, recalledRendering))
  }

  suspend fun restore(undo: RecallUndo): MessageActionResult {
    val chatId = undo.recalled.first().message.chatId
    val unchanged = dao.exists(chatId) && dao.lastMessage(chatId)?.id == undo.lastLeft
    if (unchanged) {
      undo.recalledSnippets.restore()
      putBack(undo.recalled.filter { it.swipes.isNotEmpty() }, dao.charactersOf(chatId).toSet())
      undo.recalledRendering.restore()
    }
    return doneIf(unchanged)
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
    tombstones.drop(MessagesEntityType, messages.map { RowKey.Row(it.id) })
    tombstones.drop(SwipesEntityType, swipes.map { RowKey.Row(it.id) })
  }
}

private fun doneIf(found: Boolean) = if (found) MessageActionResult.Done else MessageActionResult.Gone
