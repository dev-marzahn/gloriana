package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.generation.SummaryLeftOutOccurrence
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SummaryCountdown
import dev.marzahn.gloriana.logic.summary.SummaryFailureOccurrence
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlin.uuid.Uuid

internal class ChatSummaryStatus(
  private val snippets: SnippetRepository,
  private val scheduler: SummaryScheduler,
  private val replies: ReplyWriter,
  private val presets: PresetRepository,
  private val dismissals: SummaryWarningDismissals,
  private val problems: ProblemLog,
) {
  fun of(chat: Chat): Flow<ChatSummaryUi> {
    val chatId = chat.id
    val progress = combine(
      snippets.observeCountdown(chatId),
      scheduler.observeRunning(chatId),
      scheduler.observeFailureOccurrence(chatId),
      ::SummaryProgress,
    )
    val leftOut = replies.summaryLeftOut.map { it[chatId] }.distinctUntilChanged()
    val warnings = combine(leftOut, presets.preset(chat.presetId), dismissals.observe(chatId), ::WarningContext)
    var lastKnown = ChatSummaryUi.Empty
    return combine(progress, warnings) { progressNow, warningNow ->
      summaryUi(chat.presetId, progressNow, warningNow)
    }
      .onEach { lastKnown = it }
      .catch { cause ->
        problems.record("Summary status for chat could not be loaded", cause)
        emit(lastKnown)
      }
  }

  suspend fun on(page: ChatPage, intent: ChatIntent.Summary) {
    val chatId = page.chat.id
    when (intent) {
      ChatIntent.TrySummaryNow -> scheduler.onMessageSaved(chatId)
      ChatIntent.DismissSummaryFailure ->
        page.summary.shownFailure?.let { dismissals.dismissFailure(chatId, it.id) }
      ChatIntent.DismissPresetSummaryWarning ->
        page.summary.presetLeftOut?.let { dismissals.dismissPreset(chatId, it.occurrenceId) }
    }
  }

  private fun summaryUi(presetId: Uuid, progress: SummaryProgress, warnings: WarningContext): ChatSummaryUi {
    val state = progress.countdown
    return ChatSummaryUi(
      snippetCount = state.snippetCount,
      lastCoveredPosition = state.lastCoveredPosition,
      countdown = state.stateWhen(running = progress.writing, failed = progress.failure != null),
      shownFailure = progress.failure?.takeUnless { it.id == warnings.dismissals.failureOccurrenceId },
      presetLeftOut = presetLeftOutWarning(presetId, state.snippetCount, warnings),
    )
  }

  private fun presetLeftOutWarning(
    presetId: Uuid,
    snippetCount: Int,
    warnings: WarningContext,
  ): PresetLeftOutWarning? {
    val leftOut = warnings.leftOut ?: return null
    val currentPreset = (warnings.preset as? StoredPreset.Readable)?.preset
    val active = snippetCount > 0 && currentPreset != null && leftOut.presetId == presetId &&
      leftOut.id != warnings.dismissals.presetOccurrenceId
    return if (active) {
      PresetLeftOutWarning(leftOut.id, presetId, currentPreset.name, snippetCount)
    } else {
      null
    }
  }
}

private class SummaryProgress(
  val countdown: SummaryCountdown,
  val writing: Boolean,
  val failure: SummaryFailureOccurrence?,
)

private class WarningContext(
  val leftOut: SummaryLeftOutOccurrence?,
  val preset: StoredPreset?,
  val dismissals: ChatSummaryDismissals,
)
