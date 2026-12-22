package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.contextlog.ContextLogSummary
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.generation.HeldFailure
import dev.marzahn.gloriana.logic.generation.ImpersonationWriter
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyKind
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.generation.SummaryLeftOutOccurrence
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.rendering.storage.BlockStateRepository
import dev.marzahn.gloriana.logic.rendering.storage.ChatScriptsAllowed
import dev.marzahn.gloriana.logic.rendering.storage.TierOverrideRepository
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.settings.JavaScriptLevels
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SummaryCountdown
import dev.marzahn.gloriana.logic.summary.SummaryFailureOccurrence
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import dev.marzahn.gloriana.logic.writing.LiveWritingImprovement
import dev.marzahn.gloriana.logic.writing.WritingImprover
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebookSource
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.isAllowedOrFalse
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.state.StoredReads
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.scan
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class ChatPageSource(
  private val chats: ChatRepository,
  private val characters: CharacterRepository,
  private val replies: ReplyWriter,
  private val impersonations: ImpersonationWriter,
  private val writingImprover: WritingImprover,
  private val connections: ConnectionRepository,
  private val choices: ChatChoices,
  private val runner: TaskRunner,
  private val assets: AssetFiles,
  private val contextLogs: ContextLogs,
  private val lorebooks: ChatLorebookSource,
  private val snippets: SnippetRepository,
  private val summaryScheduler: SummaryScheduler,
  private val presets: PresetRepository,
  private val dismissals: SummaryWarningDismissals,
  private val tierOverrides: TierOverrideRepository,
  private val chatScriptsAllowed: ChatScriptsAllowed,
  private val blockStates: BlockStateRepository,
  private val javaScriptLevels: JavaScriptLevels,
  private val javaScriptGate: JavaScriptGate,
  private val regexSets: RegexSetRepository,
  private val imageLoading: ImageLoading,
  private val problems: ProblemLog,
) {
  private val gateReads = StoredReads.states(loading = false, failed = false)

  fun of(id: Uuid): Flow<ChatPageState> = chats.chat(id)
    .flatMapLatest { chat -> if (chat == null) flowOf(ChatPageState.Gone) else shownOf(chat) }

  private fun shownOf(chat: Chat): Flow<ChatPageState> {
    val live = combine(
      replies.replies,
      replies.failuresOf(chat.id),
      impersonations.impersonations,
      writingImprover.improvements,
    ) { repliesNow, failuresNow, impersonationsNow, improvementsNow ->
      LiveChat(repliesNow[chat.id], failuresNow, impersonationsNow[chat.id], improvementsNow[chat.id])
    }
    val messages = combine(chats.messages(chat.id), live, ::Pair)
      .scan(null as MessagesNow?) { before, (stored, liveNow) ->
        val failure = swipeFailureSeen(before?.swipeFailure, stored, liveNow.reply)
        MessagesNow(
          shownMessages(stored, liveNow.reply, failure?.shownIndex, liveNow.failures),
          liveNow.reply,
          liveNow.impersonation,
          liveNow.improvement,
          failure,
        )
      }
      .filterNotNull()
    val around = combine(
      choices.lists,
      keptLogsOf(chat.id),
      lorebooks.of(chat),
      summaryOf(chat),
      displayOf(chat.id),
      ::AroundTheChat,
    )
    return combine(speakerOf(chat), connectionOf(chat.connectionId), messages, around, runner.processHold) {
        speaker, connectionNow, messagesNow, aroundNow, hold ->
      val writing = messagesNow.reply is LiveReply.Writing
      ChatPageState.Shown(
        ChatPage(
          chat,
          speaker,
          connectionNow,
          messagesNow.shown,
          aroundNow.lists,
          writing,
          hold,
          aroundNow.logs,
          messagesNow.impersonation,
          aroundNow.lorebooks,
          aroundNow.summary,
          aroundNow.display,
          messagesNow.improvement,
        ),
      )
    }
  }

  private fun displayOf(chatId: Uuid): Flow<ChatDisplayState> {
    val gate = gateReads.follow(key = Unit) { flow { emit(javaScriptGate.isAllowedOrFalse()) } }
    val policy = combine(
      javaScriptLevels.level.fallingBackTo(JavaScriptLevel.Off),
      chatScriptsAllowed.observe(chatId).fallingBackTo(false),
      gate,
      ::JavaScriptPolicy,
    )
    val attachedRegexSets = regexSets.observeForChat(chatId)
      .fallingBackTo(emptyList())
      .distinctUntilChanged()
    val overrides = combine(
      tierOverrides.observeChatOverride(chatId).fallingBackTo(null),
      tierOverrides.observeMessageOverrides(chatId).fallingBackTo(emptyMap()),
      ::Pair,
    )
    return combine(
      overrides,
      policy,
      blockStates.observeStored(chatId).fallingBackTo(emptyMap()),
      attachedRegexSets,
      imageLoading.allowed.fallingBackTo(false),
    ) { (chatOverride, messageOverrides), jsPolicy, blocks, sets, loadsImages ->
      ChatDisplayState(
        chatOverride, messageOverrides, jsPolicy, blocks.mapValues { it.value.open }, sets, loadsImages,
        blockRevisions = blocks.mapValues { it.value.updatedAt },
      )
    }
  }

  private fun summaryOf(chat: Chat): Flow<ChatSummaryUi> {
    val chatId = chat.id
    val progress = combine(
      snippets.observeCountdown(chatId),
      summaryScheduler.observeRunning(chatId),
      summaryScheduler.observeFailureOccurrence(chatId),
      ::SummaryProgress,
    )
    val leftOut = replies.summaryLeftOut.map { it[chatId] }.distinctUntilChanged()
    val warnings = combine(leftOut, presets.preset(chat.presetId), dismissals.observe(chatId), ::WarningContext)
    var lastKnown = ChatSummaryUi.Empty
    return combine(progress, warnings) { progressNow, warningNow ->
      buildSummaryUi(chat.presetId, progressNow, warningNow)
    }
      .onEach { lastKnown = it }
      .catch { cause ->
        problems.record("Summary status for chat could not be loaded", cause)
        emit(lastKnown)
      }
  }

  private fun buildSummaryUi(
    presetId: Uuid,
    progress: SummaryProgress,
    warnings: WarningContext,
  ): ChatSummaryUi {
    val state = progress.countdown
    val countdown = when {
      progress.writing -> SummaryCountdownState.Writing
      progress.failure != null -> SummaryCountdownState.Overdue
      state.cutDue -> SummaryCountdownState.Due
      else -> SummaryCountdownState.Counting(state.messagesUntilCut, state.tokensUntilCut)
    }
    val shownFailure = progress.failure?.takeUnless { it.id == warnings.dismissals.failureOccurrenceId }
    val presetLeftOut = presetLeftOutWarning(presetId, state.snippetCount, warnings)
    return ChatSummaryUi(
      snippetCount = state.snippetCount,
      lastCoveredPosition = state.lastCoveredPosition,
      countdown = countdown,
      shownFailure = shownFailure,
      presetLeftOut = presetLeftOut,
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

  private fun keptLogsOf(chatId: Uuid): Flow<KeptLogs> =
    contextLogs.logs(chatId).map<List<ContextLogSummary>, KeptLogs> { logs -> KeptLogs.Known(logs.ids()) }
      .fallingBackTo(KeptLogs.Unknown)

  private fun speakerOf(chat: Chat): Flow<ChatSpeaker> {
    val id = chat.characterIds.firstOrNull() ?: return flowOf(ChatSpeaker.Deleted)
    return characters.storedCharacter(id).map { stored ->
      when (stored) {
        null -> ChatSpeaker.Deleted
        is StoredCharacter.Unreadable -> ChatSpeaker.Of(id, stored.name, avatarPath = null)
        is StoredCharacter.Readable -> stored.character.let {
          ChatSpeaker.Of(it.id, it.fields.name, it.avatar?.let(assets::pathOf))
        }
      }
    }
  }

  private fun connectionOf(id: Uuid?): Flow<Connection?> = id?.let(connections::connection) ?: flowOf(null)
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

private class AroundTheChat(
  val lists: ChoiceLists,
  val logs: KeptLogs,
  val lorebooks: ChatLorebooks,
  val summary: ChatSummaryUi,
  val display: ChatDisplayState,
)

private fun List<ContextLogSummary>.ids(): Set<Uuid> = mapTo(mutableSetOf()) { it.id }

private class LiveChat(
  val reply: LiveReply?,
  val failures: Map<Uuid, HeldFailure>,
  val impersonation: LiveImpersonation?,
  val improvement: LiveWritingImprovement?,
)

private class SwipeFailure(val reply: LiveReply.Failed, val shownIndex: Int?)

private data class MessagesNow(
  val shown: List<ShownMessage>,
  val reply: LiveReply?,
  val impersonation: LiveImpersonation?,
  val improvement: LiveWritingImprovement?,
  val swipeFailure: SwipeFailure?,
)

private fun swipeFailureSeen(before: SwipeFailure?, stored: List<ChatMessage>, reply: LiveReply?): SwipeFailure? =
  when {
    reply !is LiveReply.Failed || reply.kind != ReplyKind.Swipe -> null
    before?.reply == reply -> before
    else -> SwipeFailure(reply, stored.find { it.id == reply.messageId }?.shown?.index)
  }
