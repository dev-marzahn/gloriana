package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.chat.storage.ChatSummaryMessages
import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.connection.RequestConnections
import dev.marzahn.gloriana.logic.generation.ReplyHarness
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.tokens.CountCache
import dev.marzahn.gloriana.logic.tokens.JTokkitTokens
import dev.marzahn.gloriana.logic.tokens.LocalTokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import kotlin.uuid.Uuid

internal fun ChatLibrary.windowTokenCounter(
  tokens: TokenCounter = LocalTokenCounter(JTokkitTokens(CountCache(capacity = 100))),
): WindowTokenCounter {
  val requests = RequestConnections(connections.repository, connections.tokenFactors, connections.vault)
  return WindowTokenCounter(requests, tokens)
}

internal suspend fun ChatLibrary.insertMessage(chatId: Uuid, position: Long, text: String, clock: UpdatedAtClock) {
  val id = UuidV7IdFactory.newId()
  val now = clock.now()
  database.chatDao().insert(
    MessageEntity(id, chatId, position, MessageRole.User, null, shownSwipe = 0, hidden = false, updatedAt = now),
  )
  database.chatDao().insert(
    SwipeEntity(UuidV7IdFactory.newId(), id, 0, text, "", SwipeState.Complete, now, failedLogId = null),
  )
}

internal suspend fun ReplyHarness.insertMessage(chatId: Uuid, position: Long, text: String) {
  library.insertMessage(chatId, position, text, UpdatedAtClock())
}

internal suspend fun SnippetRepository.saveLayer0ForTest(
  chatId: Uuid,
  text: String,
  range: MessageRange,
  stale: Boolean = false,
): SnippetSaveResult {
  val expected = ChatSummaryMessages(database.chatDao()).inRange(chatId, range.firstPosition, range.lastPosition)
  val saved = writes.saveLayer0Checked(chatId, text, range, expected)
  if (stale && saved is SnippetSaveResult.Saved) {
    markStale(saved.snippet.id)
    return SnippetSaveResult.Saved(saved.snippet.copy(staleCause = StaleCause.Changed))
  }
  return saved
}

internal suspend fun SnippetRepository.savePromotionForTest(
  chatId: Uuid,
  layer: Int,
  sourceIds: List<Uuid>,
  text: String,
  stale: Boolean = false,
): SnippetSaveResult {
  val expected = snapshotSnippets(sourceIds.mapNotNull { find(it) })
  val saved = writes.savePromotionChecked(chatId, layer, sourceIds, text, expected)
  if (stale && saved is SnippetSaveResult.Saved) {
    markStale(saved.snippet.id)
    return SnippetSaveResult.Saved(saved.snippet.copy(staleCause = StaleCause.Changed))
  }
  return saved
}
