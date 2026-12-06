package dev.marzahn.gloriana.ui.contextlog

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.ui.chats.FailedRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

internal data class LogFailureWords(val failure: ReplyFailure?, val hadText: Boolean, val connection: Connection?) {
  companion object {
    val AfterRestart = LogFailureWords(failure = null, hadText = false, connection = null)
  }
}

internal fun interface LogFailureReader {
  fun words(route: ContextLogRoute): Flow<LogFailureWords>
}

internal class HeldOrRestartWords(
  private val logs: ContextLogs,
  private val chats: ChatRepository,
  private val connections: ConnectionRepository,
) : LogFailureReader {
  @OptIn(ExperimentalCoroutinesApi::class)
  override fun words(route: ContextLogRoute): Flow<LogFailureWords> =
    logs.failureOf(route.logId).flatMapLatest { logged ->
      if (logged != null) {
        flowOf(LogFailureWords(logged.failure, logged.hadText, logged.connection))
      } else {
        chatConnection(route.chatId).map { LogFailureWords.AfterRestart.copy(connection = it) }
      }
    }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun chatConnection(chatId: Uuid): Flow<Connection?> = chats.chat(chatId)
    .flatMapLatest { chat -> chat?.connectionId?.let(connections::connection) ?: flowOf(null) }
    .catch { emit(null) }
}

internal val RequestKind.failedRequest: FailedRequest
  get() = when (this) {
    RequestKind.Reply -> FailedRequest.Reply
    RequestKind.Swipe -> FailedRequest.NewSwipe
    RequestKind.Continue -> FailedRequest.Continue
    RequestKind.Impersonate -> FailedRequest.Impersonate
    RequestKind.Summarisation -> FailedRequest.Summarisation
  }
