package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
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
  private val prompts: GenerationPrompts,
  private val stream: ReplyStream,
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
    val sent = prompts.assembled(generation)
    val prompt = sent.prompt
    live.leftOut.report(generation.chatId, material.preset.id.takeIf { prompt.summaryLeftOut })
    capture.sent(sent)
    if (generation is RunningReply) capture.rewritten(generation.sentRewrites)
    generation.sentAs(capture.id)
    val request = ReplyRequest(prompt.promptSections, material.connection, material.target.factor, prompt.sent.total)
    return when (val end = stream.collect(request, generation)) {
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
