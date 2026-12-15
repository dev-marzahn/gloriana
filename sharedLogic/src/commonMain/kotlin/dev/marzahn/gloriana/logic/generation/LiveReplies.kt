package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.contextlog.RegexRewriteLog
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.prompt.PromptAsk
import dev.marzahn.gloriana.logic.storage.SummaryLeftOutEvents
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

internal enum class Interruption { Stopped, Discarded }

internal sealed class RunningGeneration(val chatId: Uuid, val material: ReplyMaterial) {
  val arrived = MutableStateFlow(ReplyText.Empty)
  val interrupted = CompletableDeferred<Interruption>()
  private val ended = MutableStateFlow<GenerationEnd?>(null)
  private val sentAs = MutableStateFlow<Uuid?>(null)

  val logId: Uuid? get() = sentAs.value

  fun sentAs(logId: Uuid) {
    sentAs.value = logId
  }

  abstract val ask: PromptAsk
  abstract val requestKind: RequestKind

  abstract fun history(messages: List<ChatMessage>): List<ChatMessage>

  fun endsWith(end: GenerationEnd): Boolean = ended.compareAndSet(null, end)

  val end: GenerationEnd? get() = ended.value
}

internal class RemovalClaim(val discarded: RunningReply?)

internal class RunningReply(
  chatId: Uuid,
  val draft: ReplyDraft,
  material: ReplyMaterial,
  val sentRewrites: RegexRewriteLog,
) : RunningGeneration(chatId, material) {
  val kind: ReplyKind = draft.kind.replyKind

  override val ask = draft.kind.ask
  override val requestKind = kind.requestKind

  override fun history(messages: List<ChatMessage>) = kind.history(messages, draft.messageId)

  val writing: Flow<Pair<Uuid, LiveReply>> =
    arrived.map { chatId to LiveReply.Writing(draft.messageId, kind, draft.startsFrom + draft.withJoint(it)) }
}

internal class RunningImpersonation(chatId: Uuid, material: ReplyMaterial) : RunningGeneration(chatId, material) {
  override val ask = PromptAsk.Impersonation
  override val requestKind = RequestKind.Impersonate

  override fun history(messages: List<ChatMessage>) = messages

  val writing: Flow<Pair<Uuid, LiveImpersonation>> =
    arrived.map { chatId to LiveImpersonation.Writing(it.text) }
}

private data class ChatsInUse(
  val busy: Set<Uuid> = emptySet(),
  val running: Map<Uuid, RunningGeneration> = emptyMap(),
) {
  fun claimed(chatId: Uuid) = copy(busy = busy + chatId)

  fun claimed(chatIds: Set<Uuid>) = copy(busy = busy + chatIds)

  fun released(chatId: Uuid) = copy(busy = busy - chatId)

  fun released(chatIds: Set<Uuid>) = copy(busy = busy - chatIds)

  fun tracking(generation: RunningGeneration) = copy(running = running + (generation.chatId to generation))

  fun forgetting(generation: RunningGeneration) =
    released(generation.chatId).copy(running = running - generation.chatId)
}

data class SummaryLeftOutOccurrence(val id: Long, val presetId: Uuid)

private data class LeftOutState(
  val nextId: Long = 1L,
  val byChat: Map<Uuid, SummaryLeftOutOccurrence> = emptyMap(),
)

internal class LeftOutSummaries : SummaryLeftOutEvents {
  private val state = MutableStateFlow(LeftOutState())

  val all: Flow<Map<Uuid, SummaryLeftOutOccurrence>> = state.map { it.byChat }.distinctUntilChanged()

  fun report(chatId: Uuid, presetId: Uuid?) = state.update { current ->
    when {
      presetId == null -> current.copy(byChat = current.byChat - chatId)
      current.byChat[chatId]?.presetId == presetId -> current
      else -> {
        val id = current.nextId
        current.copy(nextId = id + 1, byChat = current.byChat + (chatId to SummaryLeftOutOccurrence(id, presetId)))
      }
    }
  }

  override fun onChatPresetChanged(chatId: Uuid) = report(chatId, presetId = null)

  override fun onPresetSaved(presetId: Uuid) = state.update { current ->
    val remaining = current.byChat.filterValues { it.presetId != presetId }
    if (remaining.size == current.byChat.size) current else current.copy(byChat = remaining)
  }
}

private data class HeldSwipeFailure(val messageId: Uuid, val failure: HeldFailure)

internal class HeldFailures {
  private val state = MutableStateFlow<Map<Uuid, Map<Uuid, HeldSwipeFailure>>>(emptyMap())

  fun of(chatId: Uuid): Flow<Map<Uuid, HeldFailure>> = state
    .map { chats -> chats[chatId]?.mapValues { (_, entry) -> entry.failure }.orEmpty() }
    .distinctUntilChanged()

  fun remember(chatId: Uuid, messageId: Uuid, swipeId: Uuid, failure: HeldFailure) = state.update { current ->
    current + (chatId to (current[chatId].orEmpty() + (swipeId to HeldSwipeFailure(messageId, failure))))
  }

  fun forgetChat(chatId: Uuid) = state.update { it - chatId }

  fun forgetChats(chatIds: Set<Uuid>) {
    if (chatIds.isNotEmpty()) state.update { it - chatIds }
  }

  fun forgetMessages(chatId: Uuid, messageIds: Set<Uuid>) = state.update { current ->
    val ofChat = current[chatId] ?: return@update current
    val remaining = ofChat.filterValues { it.messageId !in messageIds }
    when {
      remaining.size == ofChat.size -> current
      remaining.isEmpty() -> current - chatId
      else -> current + (chatId to remaining)
    }
  }
}

internal class LiveReplies(
  val leftOut: LeftOutSummaries = LeftOutSummaries(),
) : SummaryLeftOutEvents by leftOut {
  val heldFailures = HeldFailures()
  private val inUse = MutableStateFlow(ChatsInUse())
  private val settled = MutableStateFlow<Map<Uuid, LiveReply>>(emptyMap())
  private val settledImpersonations = MutableStateFlow<Map<Uuid, LiveImpersonation>>(emptyMap())

  val replies: Flow<Map<Uuid, LiveReply>> =
    settled.withWriting(inUse) { running -> running.filterIsInstance<RunningReply>().map { it.writing } }

  val impersonations: Flow<Map<Uuid, LiveImpersonation>> =
    settledImpersonations.withWriting(inUse) { running ->
      running.filterIsInstance<RunningImpersonation>().map { it.writing }
    }

  val summaryLeftOut: Flow<Map<Uuid, SummaryLeftOutOccurrence>> = leftOut.all

  fun claim(chatId: Uuid): Boolean = chatId !in inUse.getAndUpdate { it.claimed(chatId) }.busy

  fun release(chatId: Uuid) = inUse.update { it.released(chatId) }

  suspend fun claimStoppingReplies(chatIds: Set<Uuid>) {
    var unclaimed = chatIds
    try {
      while (unclaimed.isNotEmpty()) {
        val before = inUse.getAndUpdate { it.claimed(unclaimed) }
        val claimedNow = before.claimed(unclaimed)
        unclaimed = unclaimed intersect before.busy
        unclaimed.forEach(::stop)
        if (unclaimed.isNotEmpty()) inUse.first { it != claimedNow }
      }
    } catch (cancelled: CancellationException) {
      release(chatIds - unclaimed)
      throw cancelled
    }
  }

  suspend fun claimDiscarding(chatId: Uuid, takes: (RunningReply) -> Boolean): RemovalClaim? {
    var discarded: RunningReply? = null
    while (true) {
      val before = inUse.getAndUpdate { it.claimed(chatId) }
      if (chatId !in before.busy) return RemovalClaim(discarded)
      val running = before.running[chatId]
      if (running != null && (running !is RunningReply || !takes(running))) return null
      if (running is RunningReply && running.interrupted.complete(Interruption.Discarded)) discarded = running
      inUse.first { it != before }
    }
  }

  fun release(chatIds: Set<Uuid>) = inUse.update { it.released(chatIds) }

  fun track(generation: RunningGeneration) = inUse.update { it.tracking(generation) }

  fun stop(chatId: Uuid) {
    inUse.value.running[chatId]?.interrupted?.complete(Interruption.Stopped)
  }

  fun changeSettled(change: (Map<Uuid, LiveReply>) -> Map<Uuid, LiveReply>) = settled.update(change)

  fun changeImpersonations(change: (Map<Uuid, LiveImpersonation>) -> Map<Uuid, LiveImpersonation>) =
    settledImpersonations.update(change)

  fun forget(generation: RunningGeneration) = inUse.update { it.forgetting(generation) }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun <L> Flow<Map<Uuid, L>>.withWriting(
  inUse: Flow<ChatsInUse>,
  writing: (Collection<RunningGeneration>) -> List<Flow<Pair<Uuid, L>>>,
): Flow<Map<Uuid, L>> = combine(
  inUse.map { writing(it.running.values) }.distinctUntilChanged().flatMapLatest(::joined),
  this,
) { writingNow, settledNow -> settledNow + writingNow }

private fun <L> joined(flows: List<Flow<Pair<Uuid, L>>>): Flow<Map<Uuid, L>> =
  if (flows.isEmpty()) flowOf(emptyMap()) else combine(flows) { pairs -> pairs.toMap() }
