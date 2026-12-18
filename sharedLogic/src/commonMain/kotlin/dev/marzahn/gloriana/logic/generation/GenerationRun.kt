package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.SentRequest
import dev.marzahn.gloriana.logic.prompt.AssembledPrompt
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.prompt.PromptSummary
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.variables.VariableRepository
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

private object GenerationOutcomes : RunOutcomes<GenerationEnd> {
  override val chatRemoved: GenerationEnd = GenerationEnd.ChatRemoved

  override fun interrupted(interruption: Interruption): GenerationEnd = when (interruption) {
    Interruption.Stopped -> GenerationEnd.Unfinished(UnfinishedWhy.Stopped)
    Interruption.Discarded -> GenerationEnd.Discarded
  }

  override fun failed(failure: RunFailure): GenerationEnd = GenerationEnd.Failed(failure.reason, failure.logId)

  override fun failureOf(end: GenerationEnd): RunFailure? =
    (end as? GenerationEnd.Failed)?.let { RunFailure(it.failure, it.logId) }
}

internal class GenerationRun(
  private val runner: ChatRequestRun,
  private val assembly: PromptAssembly,
  private val stream: ReplyStream,
  private val moments: MacroMoments,
  private val contextLogs: ContextLogs,
  private val variables: VariableRepository,
  private val snippets: SnippetRepository,
  private val live: LiveReplies,
) {
  suspend fun firstEnd(generation: RunningGeneration): GenerationEnd = runner.firstEnd(
    generation = generation,
    connection = generation.material.connection,
    requestName = generation.requestKind.name,
    outcomes = GenerationOutcomes,
  ) { capture -> written(generation, capture) }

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
    live.leftOut.report(generation.chatId, material.preset.id.takeIf { prompt.summaryLeftOut })
    capture.sent(generation.sent(source, moment, history.greetingId(), prompt))
    if (generation is RunningReply) contextLogs.recordRegexRewrite(capture.id, generation.sentRewrites)
    generation.sentAs(capture.id)
    val sections = prompt.promptSections
    val streamed = when (generation) {
      is RunningReply -> stream.stream(sections, material.connection, generation.draft, generation.arrived)
      is RunningImpersonation -> stream.read(sections, material.connection, generation.arrived)
    }
    streamed.reportedPromptTokens?.let {
      runner.calibrate(material.connection.id, material.target.factor, prompt.total, it)
    }
    return when (val end = streamed.end) {
      is StreamEnd.Failed -> GenerationEnd.Failed(ReplyFailure.Host(end.error), capture.id)
      is StreamEnd.Finished -> finishedBy(end.reason, prompt.writes, capture.id)
    }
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
  material.preset.name,
  source,
  greetingId,
  assembled,
)

private fun List<ChatMessage>.greetingId(): Uuid? = firstOrNull { it.isGreeting }?.id
