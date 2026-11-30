package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.ReplyText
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

internal class RunningReply(val chatId: Uuid, val draft: ReplyDraft, val material: ReplyMaterial) {
  val arrived = MutableStateFlow(ReplyText.Empty)
  val stopped = CompletableDeferred<Unit>()
  private val ended = CompletableDeferred<Unit>()

  val writing: Flow<Pair<Uuid, LiveReply>> = arrived.map { chatId to LiveReply.Writing(draft.messageId, it) }

  fun endsNow(): Boolean = ended.complete(Unit)
}

private data class ChatsInUse(
  val busy: Set<Uuid> = emptySet(),
  val running: Map<Uuid, RunningReply> = emptyMap(),
) {
  fun claimed(chatId: Uuid) = copy(busy = busy + chatId)

  fun claimed(chatIds: Set<Uuid>) = copy(busy = busy + chatIds)

  fun released(chatId: Uuid) = copy(busy = busy - chatId)

  fun released(chatIds: Set<Uuid>) = copy(busy = busy - chatIds)

  fun tracking(reply: RunningReply) = copy(running = running + (reply.chatId to reply))

  fun forgetting(reply: RunningReply) = released(reply.chatId).copy(running = running - reply.chatId)
}

internal class LiveReplies {
  private val inUse = MutableStateFlow(ChatsInUse())
  private val settled = MutableStateFlow<Map<Uuid, LiveReply>>(emptyMap())

  @OptIn(ExperimentalCoroutinesApi::class)
  val replies: Flow<Map<Uuid, LiveReply>> = combine(
    inUse.map { it.running }.distinctUntilChanged().flatMapLatest(::writing),
    settled,
  ) { writing, settled -> settled + writing }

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

  fun release(chatIds: Set<Uuid>) = inUse.update { it.released(chatIds) }

  fun track(reply: RunningReply) = inUse.update { it.tracking(reply) }

  fun stop(chatId: Uuid) {
    inUse.value.running[chatId]?.stopped?.complete(Unit)
  }

  fun changeSettled(change: (Map<Uuid, LiveReply>) -> Map<Uuid, LiveReply>) = settled.update(change)

  fun forget(reply: RunningReply) = inUse.update { it.forgetting(reply) }

  private fun writing(running: Map<Uuid, RunningReply>): Flow<Map<Uuid, LiveReply>> =
    if (running.isEmpty()) {
      flowOf(emptyMap())
    } else {
      combine(running.values.map { it.writing }) { pairs -> pairs.toMap() }
    }
}
