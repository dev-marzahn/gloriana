package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.storage.ChatSummaryMessages
import dev.marzahn.gloriana.logic.tokens.CountCache
import dev.marzahn.gloriana.logic.tokens.JTokkitTokens
import dev.marzahn.gloriana.logic.tokens.LocalTokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import kotlin.uuid.Uuid

internal fun ChatLibrary.windowTokenCounter(
  tokens: TokenCounter = LocalTokenCounter(JTokkitTokens(CountCache(capacity = 100))),
): WindowTokenCounter = WindowTokenCounter(connections.repository, connections.tokenFactors, tokens)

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
