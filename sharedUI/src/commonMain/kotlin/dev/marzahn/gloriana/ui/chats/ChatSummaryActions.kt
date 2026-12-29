package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.summary.SummaryScheduler

internal class ChatSummaryActions(
  private val scheduler: SummaryScheduler,
  private val dismissals: SummaryWarningDismissals,
) {
  suspend fun on(page: ChatPage, intent: ChatIntent.Summary) {
    val chatId = page.chat.id
    when (intent) {
      ChatIntent.TrySummaryNow -> scheduler.tryNow(chatId)
      ChatIntent.DismissSummaryFailure ->
        page.summary.shownFailure?.let { dismissals.dismissFailure(chatId, it.id) }
      ChatIntent.DismissPresetSummaryWarning ->
        page.summary.presetLeftOut?.let { dismissals.dismissPreset(chatId, it.occurrenceId) }
    }
  }
}
