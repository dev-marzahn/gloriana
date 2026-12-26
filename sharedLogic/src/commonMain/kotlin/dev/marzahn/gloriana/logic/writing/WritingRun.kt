package dev.marzahn.gloriana.logic.writing

import dev.marzahn.gloriana.logic.connection.RequestConnection
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.contextlog.SentWritingRequest
import dev.marzahn.gloriana.logic.generation.ChatRequestRun
import dev.marzahn.gloriana.logic.generation.Interruption
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.RunFailure
import dev.marzahn.gloriana.logic.generation.RunOutcomes
import dev.marzahn.gloriana.logic.generation.StreamEnd
import dev.marzahn.gloriana.logic.generation.TextRequest
import dev.marzahn.gloriana.logic.generation.TextRequests
import dev.marzahn.gloriana.logic.generation.TrackedGeneration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

internal sealed interface WritingEnd {
  data object ChatRemoved : WritingEnd

  data object Stopped : WritingEnd

  class Improved(val text: String) : WritingEnd

  class Failed(val failure: ReplyFailure, val logId: Uuid?) : WritingEnd
}

internal class ReadyImprovement(val chosen: RequestConnection, val prompt: String)

internal class RunningWritingImprovement(
  chatId: Uuid,
  val originalDraft: String,
) : TrackedGeneration<WritingEnd>(chatId) {
  val writing: Flow<Pair<Uuid, LiveWritingImprovement>> =
    arrived.map { chatId to LiveWritingImprovement.Writing(originalDraft, it.text) }
}

private object WritingOutcomes : RunOutcomes<WritingEnd> {
  override val chatRemoved: WritingEnd = WritingEnd.ChatRemoved

  override fun interrupted(interruption: Interruption): WritingEnd = WritingEnd.Stopped

  override fun failed(failure: RunFailure): WritingEnd = WritingEnd.Failed(failure.reason, failure.logId)

  override fun failureOf(end: WritingEnd): RunFailure? =
    (end as? WritingEnd.Failed)?.let { RunFailure(it.failure, it.logId) }
}

internal class WritingRun(
  private val runner: ChatRequestRun,
  private val requests: TextRequests,
) {
  suspend fun firstEnd(run: RunningWritingImprovement, ready: ReadyImprovement): WritingEnd = runner.firstEnd(
    generation = run,
    connection = ready.chosen.connection,
    requestName = RequestKind.ImproveWriting.name,
    outcomes = WritingOutcomes,
  ) { capture -> written(run, ready, capture) }

  private suspend fun written(
    run: RunningWritingImprovement,
    ready: ReadyImprovement,
    capture: ContextLogs.RequestCapture,
  ): WritingEnd {
    val request = TextRequest(run.chatId, ready.chosen, ready.prompt, run.originalDraft)
    val end = requests.send(request, run.arrived) { header, text ->
      capture.sent(SentWritingRequest(header, text))
      run.sentAs(capture.id)
    }
    return outcome(end, run.arrived.value.text, capture.id)
  }
}

private fun outcome(end: StreamEnd, text: String, logId: Uuid): WritingEnd = when (end) {
  is StreamEnd.Failed -> WritingEnd.Failed(ReplyFailure.Host(end.error), logId)
  is StreamEnd.Finished -> when (end.reason) {
    FinishReason.Refused -> WritingEnd.Failed(ReplyFailure.Refused, logId)
    FinishReason.Unfinished -> WritingEnd.Failed(ReplyFailure.EndedEarly, logId)
    FinishReason.MaxTokens -> WritingEnd.Failed(ReplyFailure.WritingTooLong, logId)
    FinishReason.Completed ->
      if (text.isBlank()) WritingEnd.Failed(ReplyFailure.GlorianaProblem, logId) else WritingEnd.Improved(text)
  }
}
