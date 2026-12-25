package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.connection.RequestConnection
import dev.marzahn.gloriana.logic.connection.RequestConnectionRead
import dev.marzahn.gloriana.logic.connection.RequestConnections
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.SentSummaryRequest
import dev.marzahn.gloriana.logic.generation.LoggedFailure
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.StreamEnd
import dev.marzahn.gloriana.logic.generation.TextRequest
import dev.marzahn.gloriana.logic.generation.TextRequests
import dev.marzahn.gloriana.logic.generation.markFailed
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
import dev.marzahn.gloriana.logic.regexscripts.ChatMacroContexts
import kotlinx.coroutines.flow.MutableStateFlow

internal sealed interface SummaryReply {
  class Text(val text: String) : SummaryReply

  class Failed(val failure: SummaryFailure.Live) : SummaryReply
}

internal class SummaryRequester(
  private val connections: RequestConnections,
  private val requests: TextRequests,
  private val contextLogs: ContextLogs,
  private val transform: SummarySourceTransform,
  private val macroContexts: ChatMacroContexts,
  private val problems: ProblemLog,
) {
  suspend fun request(
    chat: Chat,
    characterName: String,
    settings: SummarySettings,
    rawSource: String,
  ): SummaryReply {
    val connectionId = settings.summaryConnection.resolve(chat.connectionId)
    return when (val read = connectionId?.let { connections.read(it) }) {
      null, RequestConnectionRead.Gone -> SummaryReply.Failed(SummaryFailure.NoConnection)
      RequestConnectionRead.Unreadable -> SummaryReply.Failed(SummaryFailure.ConnectionUnreadable)
      is RequestConnectionRead.Readable -> send(chat, characterName, settings.summaryPrompt, rawSource, read.chosen)
    }
  }

  private suspend fun send(
    chat: Chat,
    characterName: String,
    rawPrompt: String,
    rawSource: String,
    chosen: RequestConnection,
  ): SummaryReply {
    val capture = contextLogs.capture()
    val arrived = MutableStateFlow(ReplyText.Empty)
    val failure = failingAs({ failedByGloriana(it) }) {
      val prompt = rawPrompt.expandMacros(macroContexts.snapshot(chat.id, chat).context)
      val source = transform.transform(rawSource, chat.id)
      requests.send(TextRequest(chat.id, chosen, prompt, source.text), arrived) { header, text ->
        capture.sent(
          SentSummaryRequest(header, characterName, text, source.regexScripts, source.failedRegexScripts),
        )
      }.failureToSummarise(arrived.value.text)
    }
    val text = arrived.value.text
    if (failure == null) return SummaryReply.Text(text.trim())
    capture.markFailed(LoggedFailure(failure, chosen.connection, hadText = text.isNotEmpty()))
    return SummaryReply.Failed(SummaryFailure.RequestFailed(failure, chosen.connection, capture.id))
  }

  private fun failedByGloriana(cause: Exception): ReplyFailure {
    problems.record("A summarisation request failed", cause)
    return ReplyFailure.GlorianaProblem
  }
}

private fun StreamEnd.failureToSummarise(text: String): ReplyFailure? = when (this) {
  is StreamEnd.Failed -> ReplyFailure.Host(error)
  is StreamEnd.Finished -> when (reason) {
    FinishReason.Refused -> ReplyFailure.Refused
    FinishReason.MaxTokens -> ReplyFailure.SummaryTooLong
    FinishReason.Unfinished -> ReplyFailure.EndedEarly
    FinishReason.Completed -> ReplyFailure.GlorianaProblem.takeIf { text.isBlank() }
  }
}
