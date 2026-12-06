package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.storage.ChatSummaryMessages
import kotlin.uuid.Uuid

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
    return SnippetSaveResult.Saved(saved.snippet.copy(stale = true))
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
    return SnippetSaveResult.Saved(saved.snippet.copy(stale = true))
  }
  return saved
}
