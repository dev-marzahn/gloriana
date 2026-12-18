package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionTokenFactors
import dev.marzahn.gloriana.logic.connection.TokenFactorUpdate
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import kotlin.uuid.Uuid

internal class RunFailure(val reason: ReplyFailure, val logId: Uuid?)

internal interface RunOutcomes<E> {
  val chatRemoved: E

  fun interrupted(interruption: Interruption): E

  fun failed(failure: RunFailure): E

  fun failureOf(end: E): RunFailure?
}

internal class ChatRequestRun(
  private val chats: ChatRepository,
  private val tokenFactors: ConnectionTokenFactors,
  private val contextLogs: ContextLogs,
  private val log: ProblemLog,
) {
  suspend fun <E> firstEnd(
    generation: TrackedGeneration<E>,
    connection: Connection,
    requestName: String,
    outcomes: RunOutcomes<E>,
    write: suspend (ContextLogs.RequestCapture) -> E,
  ): E = coroutineScope {
    val ends: List<Deferred<E>> = listOf(
      async { writtenOrFailed(generation, connection, requestName, outcomes, write) },
      async { outcomes.interrupted(generation.interrupted.await()) },
      async {
        chats.chat(generation.chatId).first { it == null }
        outcomes.chatRemoved
      },
    )
    val end = select { ends.forEach { candidate -> candidate.onAwait { it } } }
    coroutineContext.cancelChildren()
    end
  }

  suspend fun calibrate(connectionId: Uuid, factor: TokenFactor, sent: TokenCount, reported: Long) {
    val update = tokenFactors.calibrate(connectionId, factor, sent, reported)
    if (update is TokenFactorUpdate.Failed) log.record("The token factor could not be calibrated", update.cause)
  }

  private suspend fun <E> writtenOrFailed(
    generation: TrackedGeneration<E>,
    connection: Connection,
    requestName: String,
    outcomes: RunOutcomes<E>,
    write: suspend (ContextLogs.RequestCapture) -> E,
  ): E {
    val capture = contextLogs.capture()
    val end = failingAs({ Result.failure(it) }) { Result.success(write(capture)) }
      .getOrElse { cause -> failedUnlessChatRemoved(generation, requestName, outcomes, cause) }
    val failure = outcomes.failureOf(end)
    if (failure != null) markedFailedIfSent(failure, generation, connection, capture)
    return end
  }

  private suspend fun markedFailedIfSent(
    failure: RunFailure,
    generation: TrackedGeneration<*>,
    connection: Connection,
    capture: ContextLogs.RequestCapture,
  ) {
    if (failure.logId == null) return
    val logged = failure.reason.toRequestFailure() ?: return
    val hadText = generation.arrived.value.text.isNotEmpty()
    capture.failed(logged, LoggedFailure(failure.reason, connection, hadText))
  }

  private suspend fun <E> failedUnlessChatRemoved(
    generation: TrackedGeneration<E>,
    requestName: String,
    outcomes: RunOutcomes<E>,
    cause: Throwable,
  ): E {
    if (chats.chat(generation.chatId).first() == null) return outcomes.chatRemoved
    log.record("The $requestName request could not be written", cause)
    return outcomes.failed(RunFailure(ReplyFailure.GlorianaProblem, generation.logId))
  }
}
