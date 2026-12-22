package dev.marzahn.gloriana.ui.summary

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.contextlog.ContextLogSummary
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.generation.SummaryLeftOutOccurrence
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.summary.Snippet
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SummaryCountdown
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlin.uuid.Uuid

internal sealed interface SummaryLoad {
  data object Loading : SummaryLoad

  data object Gone : SummaryLoad

  data object CouldNotLoad : SummaryLoad

  class Ready(val chatId: Uuid, val stored: ChatAndStored, val live: SchedulerSnapshot) : SummaryLoad
}

internal class ChatAndStored(
  val readOnly: Boolean,
  val preset: Preset?,
  val snippets: List<Snippet>,
  val messages: List<ChatMessage>,
  val countdown: SummaryCountdown,
  val settings: SummarySettings,
)

internal class SchedulerSnapshot(
  val running: Boolean,
  val regeneratingId: Uuid?,
  val chatFailure: SummaryFailure?,
  val regenerationFailures: Map<Uuid, SummaryFailure>,
  val summaryLeftOut: SummaryLeftOutOccurrence?,
  val keptLogs: Set<Uuid>,
)

private class ChatMeta(val readOnly: Boolean, val preset: Preset?, val settings: SummarySettings)

private class ChatHistory(
  val snippets: List<Snippet>,
  val messages: List<ChatMessage>,
  val countdown: SummaryCountdown,
)

private class RunState(val running: Boolean, val regeneratingId: Uuid?, val chatFailure: SummaryFailure?)

private class FailureAndLogs(
  val regenerationFailures: Map<Uuid, SummaryFailure>,
  val summaryLeftOut: SummaryLeftOutOccurrence?,
  val keptLogs: Set<Uuid>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SummaryPageSource(
  private val chats: ChatRepository,
  private val characters: CharacterRepository,
  private val presets: PresetRepository,
  private val snippets: SnippetRepository,
  private val settings: SummarySettingsStore,
  private val scheduler: SummaryScheduler,
  private val replies: ReplyWriter,
  private val contextLogs: ContextLogs,
) {
  internal fun observe(chatId: Uuid): Flow<SummaryLoad> = chats.chat(chatId)
    .flatMapLatest { chat -> if (chat == null) flowOf(SummaryLoad.Gone) else observeReady(chat) }
    .onStart { emit(SummaryLoad.Loading) }
    .fallingBackTo(SummaryLoad.CouldNotLoad)

  private fun observeReady(chat: Chat): Flow<SummaryLoad> {
    val meta = combine(readOnlyOf(chat), presetOf(chat), settings.observe(), ::ChatMeta)
    val history = combine(
      snippets.observeSnippets(chat.id),
      chats.messages(chat.id),
      snippets.observeCountdown(chat.id),
      ::ChatHistory,
    )
    val stored = combine(meta, history) { m, h ->
      ChatAndStored(m.readOnly, m.preset, h.snippets, h.messages, h.countdown, m.settings)
    }
    val runState = combine(
      scheduler.observeRunning(chat.id),
      scheduler.observeRegeneratingSnippet(chat.id),
      scheduler.observeFailure(chat.id),
      ::RunState,
    )
    val failureAndLogs = combine(
      scheduler.observeRegenerationFailures(chat.id),
      replies.summaryLeftOut.map { it[chat.id] },
      keptLogsOf(chat.id),
      ::FailureAndLogs,
    )
    val live = combine(runState, failureAndLogs) { r, f ->
      SchedulerSnapshot(
        r.running,
        r.regeneratingId,
        r.chatFailure,
        f.regenerationFailures,
        f.summaryLeftOut,
        f.keptLogs,
      )
    }
    return combine(stored, live) { data, runtime -> SummaryLoad.Ready(chat.id, data, runtime) }
  }

  private fun readOnlyOf(chat: Chat): Flow<Boolean> {
    val id = chat.characterIds.firstOrNull() ?: return flowOf(true)
    return characters.storedCharacter(id).map { it == null }
  }

  private fun presetOf(chat: Chat): Flow<Preset?> = presets.preset(chat.presetId).map { stored ->
    (stored as? StoredPreset.Readable)?.preset
  }

  private fun keptLogsOf(chatId: Uuid): Flow<Set<Uuid>> =
    contextLogs.logs(chatId)
      .map<List<ContextLogSummary>, Set<Uuid>> { logs -> logs.mapTo(mutableSetOf()) { it.id } }
      .fallingBackTo(emptySet())
}
