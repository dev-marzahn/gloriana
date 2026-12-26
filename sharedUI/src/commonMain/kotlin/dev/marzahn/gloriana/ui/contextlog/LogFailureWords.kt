package dev.marzahn.gloriana.ui.contextlog

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.ui.chats.FailedRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

internal sealed interface LogFailureWords {
  data class Held(val failure: ReplyFailure, val connection: Connection, val hadText: Boolean) : LogFailureWords

  data class AfterRestart(val connection: Connection? = null) : LogFailureWords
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
        flowOf(LogFailureWords.Held(logged.failure, logged.connection, logged.hadText))
      } else {
        chatConnection(route.chatId).map(LogFailureWords::AfterRestart)
      }
    }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun chatConnection(chatId: Uuid): Flow<Connection?> = chats.chat(chatId)
    .flatMapLatest { chat -> chat?.connectionId?.let(connections::connection) ?: flowOf(null) }
    .fallingBackTo(null)
}

internal val RequestKind.failedRequest: FailedRequest
  get() = when (this) {
    RequestKind.Reply -> FailedRequest.Reply
    RequestKind.Swipe -> FailedRequest.NewSwipe
    RequestKind.Continue -> FailedRequest.Continue
    RequestKind.Impersonate -> FailedRequest.Impersonate
    RequestKind.ImproveWriting -> FailedRequest.ImproveWriting
    RequestKind.Summarisation -> FailedRequest.Summarisation
  }
