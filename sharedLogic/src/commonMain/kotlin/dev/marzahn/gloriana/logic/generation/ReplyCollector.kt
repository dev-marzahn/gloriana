package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionTokenFactors
import dev.marzahn.gloriana.logic.connection.TokenFactorUpdate
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class ReplyRequest(
  val sections: List<PromptSection>,
  val connection: Connection,
  val factor: TokenFactor,
  val sentTokens: TokenCount,
)

internal sealed interface StreamEnd {
  data class Finished(val reason: FinishReason) : StreamEnd

  data class Failed(val error: ModelApiError) : StreamEnd
}

internal class ReplyCollector(
  private val api: ModelApi,
  private val tokenFactors: ConnectionTokenFactors,
  private val log: ProblemLog,
) {
  suspend fun collect(request: ReplyRequest, arrived: MutableStateFlow<ReplyText>): StreamEnd {
    var end: StreamEnd = StreamEnd.Finished(FinishReason.Unfinished)
    var reportedPromptTokens: Long? = null
    api.reply(request.sections, request.connection).collect { event ->
      when (event) {
        is ModelEvent.TextDelta -> arrived.update { it + ReplyText(event.text, "") }
        is ModelEvent.ReasoningDelta -> arrived.update { it + ReplyText("", event.text) }
        is ModelEvent.Usage -> reportedPromptTokens = event.promptTokens ?: reportedPromptTokens
        is ModelEvent.Finish -> end = StreamEnd.Finished(event.reason)
        is ModelEvent.Failed -> end = StreamEnd.Failed(event.error)
      }
    }
    reportedPromptTokens?.let { calibrate(request, it) }
    return end
  }

  private suspend fun calibrate(request: ReplyRequest, reported: Long) {
    val update = tokenFactors.calibrate(request.connection.id, request.factor, request.sentTokens, reported)
    if (update is TokenFactorUpdate.Failed) log.record("The token factor could not be calibrated", update.cause)
  }
}
