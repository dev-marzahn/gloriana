package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.chat.storage.DraftSettled
import dev.marzahn.gloriana.logic.chat.storage.ReplyRows
import dev.marzahn.gloriana.logic.connection.ConnectionTokenFactors
import dev.marzahn.gloriana.logic.connection.TokenFactorUpdate
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.contextlog.SentRequest
import dev.marzahn.gloriana.logic.prompt.AssembledPrompt
import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlin.time.Instant
import kotlin.uuid.Uuid

private sealed interface ReplyEnd {
  data object ChatRemoved : ReplyEnd

  sealed interface Saved : ReplyEnd {
    val state: SwipeState
  }

  data object Completed : Saved {
    override val state = SwipeState.Complete
  }

  sealed interface Kept : Saved {
    fun shown(messageId: Uuid): LiveReply
  }

  class Failed(val failure: ReplyFailure) : Kept {
    override val state = SwipeState.Failed

    override fun shown(messageId: Uuid) = LiveReply.Failed(messageId, failure)
  }

  class Unfinished(private val why: UnfinishedWhy) : Kept {
    override val state = SwipeState.Unfinished

    override fun shown(messageId: Uuid) = LiveReply.Unfinished(messageId, why)
  }
}

private sealed interface Saving {
  class Done(val settled: DraftSettled) : Saving

  class NotSaved(val failure: ReplyFailure) : Saving

  data object MessageGone : Saving
}

internal class ReplyRun(
  private val chats: ChatRepository,
  private val rows: ReplyRows,
  private val assembly: PromptAssembly,
  private val stream: ReplyStream,
  private val tokenFactors: ConnectionTokenFactors,
  private val live: LiveReplies,
  private val log: ProblemLog,
  private val moments: MacroMoments,
  private val contextLogs: ContextLogs,
) {
  suspend fun writeAndSettle(reply: RunningReply) {
    val end = firstEnd(reply)
    withContext(NonCancellable) { settle(reply, end) }
  }

  suspend fun settleCutOffByBackgroundTime(reply: RunningReply) =
    settle(reply, ReplyEnd.Unfinished(UnfinishedWhy.BackgroundTimeRanOut))

  private suspend fun firstEnd(reply: RunningReply): ReplyEnd = coroutineScope {
    val ends: List<Deferred<ReplyEnd>> = listOf(
      async { writtenOrFailed(reply) },
      async {
        reply.stopped.await()
        ReplyEnd.Unfinished(UnfinishedWhy.Stopped)
      },
      async {
        chats.chat(reply.chatId).first { it == null }
        ReplyEnd.ChatRemoved
      },
    )
    val end = select { ends.forEach { candidate -> candidate.onAwait { it } } }
    coroutineContext.cancelChildren()
    end
  }

  private suspend fun writtenOrFailed(reply: RunningReply): ReplyEnd {
    val capture = contextLogs.capture()
    val end = failingAs({ Result.failure(it) }) { Result.success(written(reply, capture)) }
      .getOrElse { cause -> failedUnlessChatRemoved(reply, cause) }
    if (end is ReplyEnd.Failed) end.failure.logged()?.let { capture.failed(it) }
    return end
  }

  private suspend fun failedUnlessChatRemoved(reply: RunningReply, cause: Throwable): ReplyEnd {
    if (chats.chat(reply.chatId).first() == null) return ReplyEnd.ChatRemoved
    log.record("A reply could not be written", cause)
    return ReplyEnd.Failed(ReplyFailure.GlorianaProblem)
  }

  private suspend fun written(reply: RunningReply, capture: ContextLogs.RequestCapture): ReplyEnd {
    val material = reply.material
    val history = chats.messages(reply.chatId).first().filterNot { it.id == reply.draft.messageId }
    val moment = moments.now()
    val prompt = assembly.assemble(material.prompt, history, moment, reply.chatId, material.target)
    capture.sent(material.sent(reply.chatId, moment, history.greetingId(), prompt))
    val streamed = stream.stream(prompt.promptSections, material.connection, reply.draft, reply.arrived)
    streamed.reportedPromptTokens?.let { calibrate(material, prompt.total, it) }
    return when (val end = streamed.end) {
      is StreamEnd.Failed -> ReplyEnd.Failed(ReplyFailure.Host(end.error))
      is StreamEnd.Finished -> finishedBy(end.reason)
    }
  }

  private suspend fun calibrate(material: ReplyMaterial, sent: TokenCount, reported: Long) {
    val update = tokenFactors.calibrate(material.connection.id, material.target.factor, sent, reported)
    if (update is TokenFactorUpdate.Failed) log.record("The token factor could not be calibrated", update.cause)
  }

  private fun finishedBy(reason: FinishReason): ReplyEnd = when (reason) {
    FinishReason.Completed, FinishReason.MaxTokens -> ReplyEnd.Completed
    FinishReason.Refused -> ReplyEnd.Failed(ReplyFailure.Refused)
    FinishReason.Unfinished -> ReplyEnd.Unfinished(UnfinishedWhy.StreamEnded)
  }

  private suspend fun settle(reply: RunningReply, end: ReplyEnd) {
    if (!reply.endsNow()) return
    when (end) {
      ReplyEnd.ChatRemoved -> live.changeSettled { it - reply.chatId }
      is ReplyEnd.Saved -> {
        val saving = saved(reply, end)
        live.changeSettled { shown -> shownAfter(shown, reply, end, saving) }
      }
    }
  }

  private suspend fun saved(reply: RunningReply, end: ReplyEnd.Saved): Saving = failingAs({ cause ->
    log.record("A reply could not be saved", cause)
    Saving.NotSaved(if (cause.isStorageFull()) ReplyFailure.NotSavedStorageFull else ReplyFailure.NotSaved)
  }) { rows.settle(reply.draft, reply.arrived.value, end.state)?.let(Saving::Done) ?: Saving.MessageGone }

  private fun shownAfter(
    shown: Map<Uuid, LiveReply>,
    reply: RunningReply,
    end: ReplyEnd.Saved,
    saving: Saving,
  ): Map<Uuid, LiveReply> {
    val messageId = reply.draft.messageId
    return when (saving) {
      is Saving.NotSaved -> shown + (reply.chatId to LiveReply.Failed(messageId, saving.failure))
      Saving.MessageGone -> shown - reply.chatId
      is Saving.Done -> when (saving.settled) {
        DraftSettled.MessageRemoved, DraftSettled.PreviousSwipeKept -> shown
        DraftSettled.SwipeAdded -> when (end) {
          ReplyEnd.Completed -> shown - reply.chatId
          is ReplyEnd.Kept -> shown + (reply.chatId to end.shown(messageId))
        }
      }
    }
  }
}

private fun ReplyMaterial.sent(chatId: Uuid, moment: MacroMoment, greetingId: Uuid?, assembled: AssembledPrompt) =
  SentRequest(
    chatId,
    RequestKind.Reply,
    Instant.fromEpochMilliseconds(moment.clock.epochMillis),
    connection.fields,
    presetName,
    prompt,
    greetingId,
    assembled,
  )

private fun List<ChatMessage>.greetingId(): Uuid? = firstOrNull { it.isGreeting }?.id

private fun ReplyFailure.logged(): RequestFailure? = when (this) {
  is ReplyFailure.Host -> error.logged()
  ReplyFailure.Refused -> RequestFailure.Refused
  ReplyFailure.GlorianaProblem -> RequestFailure.GlorianaProblem
  ReplyFailure.NotSaved, ReplyFailure.NotSavedStorageFull -> null
}

private fun ModelApiError.logged(): RequestFailure = when (this) {
  ModelApiError.Unreachable -> RequestFailure.Unreachable
  ModelApiError.Timeout -> RequestFailure.Timeout
  is ModelApiError.KeyRejected -> RequestFailure.KeyRejected
  is ModelApiError.RateLimited -> RequestFailure.RateLimited
  is ModelApiError.HostError -> RequestFailure.HostError
  ModelApiError.PlainHttpToPublicHost, ModelApiError.LocalNetworkDenied, ModelApiError.BadAddress,
  ModelApiError.BadHeader, ModelApiError.StreamNotBoolean -> RequestFailure.NotSent
  is ModelApiError.KeysMissing, is ModelApiError.KeysNotOpened -> RequestFailure.KeysNotReady
  ModelApiError.Unexpected -> RequestFailure.GlorianaProblem
}
