package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.connection.RequestConnection
import dev.marzahn.gloriana.logic.contextlog.RequestHeader
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class TextRequest(val chatId: Uuid, val to: RequestConnection, val prompt: String, val input: String)

internal class TextRequests(
  private val collector: ReplyCollector,
  private val tokens: TokenCounter,
  private val clock: UpdatedAtClock,
) {
  suspend fun send(
    request: TextRequest,
    arrived: MutableStateFlow<ReplyText>,
    log: suspend (RequestHeader, PromptedText) -> Unit,
  ): StreamEnd {
    val connection = request.to.connection
    val text = PromptedText(counted(request.prompt, request.to), counted(request.input, request.to))
    log(RequestHeader(request.chatId, Instant.fromEpochMilliseconds(clock.now()), connection.fields), text)
    return collector.collect(ReplyRequest(text.sections, connection, request.to.factor, text.total), arrived)
  }

  private suspend fun counted(text: String, to: RequestConnection) =
    CountedText(text, tokens.count(text, to.connection.fields.model, to.factor))
}
