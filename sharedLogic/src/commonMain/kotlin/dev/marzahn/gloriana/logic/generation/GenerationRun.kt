package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.ConnectionTokenFactors
import dev.marzahn.gloriana.logic.connection.TokenFactorUpdate
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.SentRequest
import dev.marzahn.gloriana.logic.prompt.AssembledPrompt
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.prompt.PromptSummary
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.variables.VariableRepository
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal sealed interface GenerationEnd {
  data object ChatRemoved : GenerationEnd

  data object Discarded : GenerationEnd

  sealed interface Saved : GenerationEnd {
    val swipeEnd: SwipeEnd
    val writes: AssemblyWrites
  }

  class Completed(override val writes: AssemblyWrites) : Saved {
    override val swipeEnd = SwipeEnd.Complete
  }

  sealed interface Kept : Saved {
    override val writes: AssemblyWrites get() = AssemblyWrites.None
  }

  class Failed(val failure: ReplyFailure, val logId: Uuid?) : Kept {
    override val swipeEnd = SwipeEnd.Failed(logId)
  }

  class Unfinished(val why: UnfinishedWhy) : Kept {
    override val swipeEnd = SwipeEnd.Unfinished
  }
}

internal class GenerationRun(
  private val chats: ChatRepository,
  private val assembly: PromptAssembly,
  private val stream: ReplyStream,
  private val tokenFactors: ConnectionTokenFactors,
  private val log: ProblemLog,
  private val moments: MacroMoments,
  private val contextLogs: ContextLogs,
  private val variables: VariableRepository,
  private val snippets: SnippetRepository,
  private val live: LiveReplies,
) {
  suspend fun firstEnd(generation: RunningGeneration): GenerationEnd = coroutineScope {
    val ends: List<Deferred<GenerationEnd>> = listOf(
      async { writtenOrFailed(generation) },
      async {
        when (generation.interrupted.await()) {
          Interruption.Stopped -> GenerationEnd.Unfinished(UnfinishedWhy.Stopped)
          Interruption.Discarded -> GenerationEnd.Discarded
        }
      },
      async {
        chats.chat(generation.chatId).first { it == null }
        GenerationEnd.ChatRemoved
      },
    )
    val end = select { ends.forEach { candidate -> candidate.onAwait { it } } }
    coroutineContext.cancelChildren()
    end
  }

  private suspend fun writtenOrFailed(generation: RunningGeneration): GenerationEnd {
    val capture = contextLogs.capture()
    val end = failingAs({ Result.failure(it) }) { Result.success(written(generation, capture)) }
      .getOrElse { cause -> failedUnlessChatRemoved(generation, cause) }
    if (end is GenerationEnd.Failed) markedFailedIfSent(end, generation, capture)
    return end
  }

  private suspend fun markedFailedIfSent(
    end: GenerationEnd.Failed,
    generation: RunningGeneration,
    capture: ContextLogs.RequestCapture,
  ) {
    if (end.logId == null) return
    val logged = end.failure.logged() ?: return
    val hadText = generation.arrived.value.text.isNotEmpty()
    capture.failed(logged, LoggedFailure(end.failure, generation.material.connection, hadText))
  }

  private suspend fun failedUnlessChatRemoved(generation: RunningGeneration, cause: Throwable): GenerationEnd {
    if (chats.chat(generation.chatId).first() == null) return GenerationEnd.ChatRemoved
    log.record("The ${generation.requestKind.name} request could not be written", cause)
    return GenerationEnd.Failed(ReplyFailure.GlorianaProblem, generation.logId)
  }

  private suspend fun written(generation: RunningGeneration, capture: ContextLogs.RequestCapture): GenerationEnd {
    val material = generation.material
    val snapshot = snippets.promptHistory(generation.chatId)
    val source = material.prompt.copy(summary = PromptSummary.from(snapshot.summary))
    val history = generation.history(snapshot.messages)
    val moment = moments.now()
    val prompt = assembly.assemble(
      source,
      history,
      generation.ask,
      moment,
      generation.chatId,
      material.target,
      variables.inChat(generation.chatId),
    )
    live.reportSummaryLeftOut(generation.chatId, prompt.summaryLeftOut)
    capture.sent(generation.sent(source, moment, history.greetingId(), prompt))
    generation.sentAs(capture.id)
    val sections = prompt.promptSections
    val streamed = when (generation) {
      is RunningReply -> stream.stream(sections, material.connection, generation.draft, generation.arrived)
      is RunningImpersonation -> stream.read(sections, material.connection, generation.arrived)
    }
    streamed.reportedPromptTokens?.let { calibrate(material, prompt.total, it) }
    return when (val end = streamed.end) {
      is StreamEnd.Failed -> GenerationEnd.Failed(ReplyFailure.Host(end.error), capture.id)
      is StreamEnd.Finished -> finishedBy(end.reason, prompt.writes, capture.id)
    }
  }

  private suspend fun calibrate(material: ReplyMaterial, sent: TokenCount, reported: Long) {
    val update = tokenFactors.calibrate(material.connection.id, material.target.factor, sent, reported)
    if (update is TokenFactorUpdate.Failed) log.record("The token factor could not be calibrated", update.cause)
  }

  private fun finishedBy(reason: FinishReason, writes: AssemblyWrites, logId: Uuid): GenerationEnd = when (reason) {
    FinishReason.Completed, FinishReason.MaxTokens -> GenerationEnd.Completed(writes)
    FinishReason.Refused -> GenerationEnd.Failed(ReplyFailure.Refused, logId)
    FinishReason.Unfinished -> GenerationEnd.Unfinished(UnfinishedWhy.StreamEnded)
  }
}

private fun RunningGeneration.sent(
  source: PromptSource,
  moment: MacroMoment,
  greetingId: Uuid?,
  assembled: AssembledPrompt,
) = SentRequest(
  chatId,
  requestKind,
  Instant.fromEpochMilliseconds(moment.clock.epochMillis),
  material.connection.fields,
  material.presetName,
  source,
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
