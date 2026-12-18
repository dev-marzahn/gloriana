package dev.marzahn.gloriana.logic.writing

import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.connection.api.TextSection
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.contextlog.SentWritingRequest
import dev.marzahn.gloriana.logic.generation.ChatRequestRun
import dev.marzahn.gloriana.logic.generation.Interruption
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyStream
import dev.marzahn.gloriana.logic.generation.RunFailure
import dev.marzahn.gloriana.logic.generation.RunOutcomes
import dev.marzahn.gloriana.logic.generation.StreamEnd
import dev.marzahn.gloriana.logic.generation.TrackedGeneration
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import dev.marzahn.gloriana.logic.tokens.summed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal sealed interface WritingEnd {
  data object ChatRemoved : WritingEnd

  data object Stopped : WritingEnd

  class Improved(val text: String) : WritingEnd

  class Failed(val failure: ReplyFailure, val logId: Uuid?) : WritingEnd
}

internal class ReadyImprovement(val connection: Connection, val factor: TokenFactor, val prompt: String)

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
  private val stream: ReplyStream,
  private val tokens: TokenCounter,
  private val clock: UpdatedAtClock,
) {
  suspend fun firstEnd(run: RunningWritingImprovement, ready: ReadyImprovement): WritingEnd = runner.firstEnd(
    generation = run,
    connection = ready.connection,
    requestName = RequestKind.ImproveWriting.name,
    outcomes = WritingOutcomes,
  ) { capture -> written(run, ready, capture) }

  private suspend fun written(
    run: RunningWritingImprovement,
    ready: ReadyImprovement,
    capture: ContextLogs.RequestCapture,
  ): WritingEnd {
    val model = ready.connection.fields.model
    val promptTokens = tokens.count(ready.prompt, model, ready.factor)
    val draftTokens = tokens.count(run.originalDraft, model, ready.factor)
    capture.sent(
      SentWritingRequest(
        chatId = run.chatId,
        sentAt = Instant.fromEpochMilliseconds(clock.now()),
        connection = ready.connection.fields,
        promptText = ready.prompt,
        promptTokens = promptTokens,
        draftText = run.originalDraft,
        draftTokens = draftTokens,
      ),
    )
    run.sentAs(capture.id)
    val sections = listOf(
      TextSection(SectionRole.System, ready.prompt),
      TextSection(SectionRole.User, run.originalDraft),
    )
    val streamed = stream.read(sections, ready.connection, run.arrived)
    streamed.reportedPromptTokens?.let {
      runner.calibrate(ready.connection.id, ready.factor, listOf(promptTokens, draftTokens).summed(), it)
    }
    return outcome(streamed.end, run.arrived.value.text, capture.id)
  }
}

private fun outcome(end: StreamEnd, text: String, logId: Uuid): WritingEnd = when (end) {
  is StreamEnd.Failed -> WritingEnd.Failed(ReplyFailure.Host(end.error), logId)
  is StreamEnd.Finished -> when (end.reason) {
    FinishReason.Refused -> WritingEnd.Failed(ReplyFailure.Refused, logId)
    FinishReason.Unfinished -> WritingEnd.Failed(ReplyFailure.Host(ModelApiError.Unexpected), logId)
    FinishReason.Completed, FinishReason.MaxTokens ->
      if (text.isBlank()) WritingEnd.Failed(ReplyFailure.GlorianaProblem, logId) else WritingEnd.Improved(text)
  }
}
