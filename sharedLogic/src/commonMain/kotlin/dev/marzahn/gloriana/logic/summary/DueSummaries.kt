package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.ChatRepository
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

internal class DueSummaries(
  private val chats: ChatRepository,
  private val snippets: SnippetRepository,
  private val settings: SummarySettingsStore,
  private val windowTokens: WindowTokenCounter,
) {
  suspend fun next(chatId: Uuid): DueSummaryWork? {
    val chat = chats.chat(chatId).first() ?: return null
    val current = settings.current()
    val window = snippets.observeVerbatimWindow(chatId).first()
    return dueCut(window, current) { windowTokens.count(chat, window.countedMessages).tokens }
      ?: duePromotion(snippets.summary(chatId), current)
  }
}
