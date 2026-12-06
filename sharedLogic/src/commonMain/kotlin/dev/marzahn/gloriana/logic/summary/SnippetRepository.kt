package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.chatMessagesSnapshot
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.readTransaction
import dev.marzahn.gloriana.logic.summary.storage.SnippetDao
import dev.marzahn.gloriana.logic.summary.storage.SnippetEntity
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class SnippetRepository internal constructor(
  internal val database: GlorianaDatabase,
  private val dao: SnippetDao,
  internal val writes: SnippetWrites,
  private val chats: ChatRepository,
  private val settings: SummarySettingsStore,
) {
  fun observeVerbatimWindow(chatId: Uuid): Flow<VerbatimWindow> =
    combine(chats.messages(chatId), dao.observeLastCoveredPosition(chatId)) { messages, lastCovered ->
      VerbatimWindow.of(messages, lastCovered)
    }.distinctUntilChanged()

  fun observeCountdown(chatId: Uuid): Flow<SummaryCountdown> =
    combine(observeVerbatimWindow(chatId), settings.observe()) { window, summarySettings ->
      val threshold = summarySettings.cutThreshold
      SummaryCountdown(
        countedMessages = window.countedSize,
        threshold = threshold,
        messagesUntilCut = (threshold - window.countedSize).coerceAtLeast(0),
        tokenLimit = summarySettings.verbatimTokens,
      )
    }.distinctUntilChanged()

  fun observeSnippets(chatId: Uuid): Flow<List<Snippet>> =
    dao.observeAll(chatId).map { rows -> rows.map(SnippetEntity::toSnippet) }.distinctUntilChanged()

  suspend fun find(snippetId: Uuid): Snippet? = dao.find(snippetId)?.toSnippet()

  suspend fun summary(chatId: Uuid): List<Snippet> = dao.summary(chatId).map(SnippetEntity::toSnippet)

  suspend fun summarySnapshot(chatId: Uuid): SummarySnapshot = database.readTransaction {
    dao.readSummarySnapshot(chatId)
  }

  suspend fun promptHistory(chatId: Uuid): PromptHistorySnapshot = database.readTransaction {
    PromptHistorySnapshot(database.chatMessagesSnapshot(chatId), dao.readSummarySnapshot(chatId))
  }

  suspend fun layers(chatId: Uuid): List<SnippetLayer> = groupByLayer(dao.all(chatId).map(SnippetEntity::toSnippet))

  suspend fun sourcesOf(snippetId: Uuid): List<Snippet> = dao.sourcesOf(snippetId).map(SnippetEntity::toSnippet)

  suspend fun updateText(snippetId: Uuid, text: String): SnippetWriteResult = writes.updateText(snippetId, text)

  suspend fun markStale(snippetId: Uuid): SnippetWriteResult = writes.markStale(snippetId)
}

private suspend fun SnippetDao.readSummarySnapshot(chatId: Uuid): SummarySnapshot =
  SummarySnapshot(summary(chatId).map(SnippetEntity::toSnippet), lastCoveredPosition(chatId))

private fun groupByLayer(snippets: List<Snippet>): List<SnippetLayer> =
  snippets.groupBy { it.layer }.entries.sortedBy { it.key }.map { (layer, rows) -> SnippetLayer(layer, rows) }
