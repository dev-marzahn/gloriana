package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import kotlin.uuid.Uuid

sealed interface ReplyStartResult {
  data class Started(val messageId: Uuid) : ReplyStartResult

  data object Impersonating : ReplyStartResult

  data object MessageNotLive : ReplyStartResult

  data object ChatGone : ReplyStartResult

  data object CharacterGone : ReplyStartResult

  data object CharacterUnreadable : ReplyStartResult

  data object PersonaGone : ReplyStartResult

  data object PresetGone : ReplyStartResult

  data object PresetUnreadable : ReplyStartResult

  data object NoConnection : ReplyStartResult

  data object ConnectionGone : ReplyStartResult

  data object ConnectionUnreadable : ReplyStartResult

  data class KeysNotReady(val connection: Connection, val error: ModelApiError) : ReplyStartResult

  data object ReplyRunning : ReplyStartResult

  data object NothingToRetry : ReplyStartResult

  data object NothingToSend : ReplyStartResult

  data object StorageFull : ReplyStartResult

  data object Failed : ReplyStartResult
}

enum class UnfinishedWhy { Stopped, BackgroundTimeRanOut, StreamEnded }

sealed interface ReplyFailure {
  data class Host(val error: ModelApiError) : ReplyFailure

  data object Refused : ReplyFailure

  data object SummaryTooLong : ReplyFailure

  data object WritingTooLong : ReplyFailure

  data object EndedEarly : ReplyFailure

  data object GlorianaProblem : ReplyFailure

  data object NotSaved : ReplyFailure

  data object NotSavedStorageFull : ReplyFailure
}

internal fun Exception.notSavedFailure(): ReplyFailure =
  if (isStorageFull()) ReplyFailure.NotSavedStorageFull else ReplyFailure.NotSaved

internal suspend fun ContextLogs.RequestCapture.markFailed(held: LoggedFailure) {
  held.failure.toRequestFailure()?.let { failed(it, held) }
}

private fun ReplyFailure.toRequestFailure(): RequestFailure? = when (this) {
  is ReplyFailure.Host -> error.toRequestFailure()
  ReplyFailure.Refused -> RequestFailure.Refused
  ReplyFailure.SummaryTooLong -> RequestFailure.SummaryTooLong
  ReplyFailure.WritingTooLong -> RequestFailure.WritingTooLong
  ReplyFailure.EndedEarly -> RequestFailure.EndedEarly
  ReplyFailure.GlorianaProblem -> RequestFailure.GlorianaProblem
  ReplyFailure.NotSaved, ReplyFailure.NotSavedStorageFull -> null
}

private fun ModelApiError.toRequestFailure(): RequestFailure = when (this) {
  ModelApiError.Unreachable -> RequestFailure.Unreachable
  ModelApiError.Timeout -> RequestFailure.Timeout
  is ModelApiError.KeyRejected -> RequestFailure.KeyRejected
  is ModelApiError.RateLimited -> RequestFailure.RateLimited
  is ModelApiError.HostError -> RequestFailure.HostError
  ModelApiError.PlainHttpToPublicHost, ModelApiError.LocalNetworkDenied, ModelApiError.BadAddress,
  ModelApiError.BadHeader, ModelApiError.StreamNotBoolean -> RequestFailure.NotSent
  is ModelApiError.KeysMissing, is ModelApiError.KeysNotOpened -> RequestFailure.KeysNotReady
  ModelApiError.Unexpected -> RequestFailure.GlorianaProblem
}

sealed class ReplyKind(internal val requestKind: RequestKind) {
  internal open fun history(messages: List<ChatMessage>, messageId: Uuid): List<ChatMessage> =
    messages.filterNot { it.id == messageId }

  data object Reply : ReplyKind(RequestKind.Reply)

  data object Swipe : ReplyKind(RequestKind.Swipe)

  data object Continue : ReplyKind(RequestKind.Continue) {
    override fun history(messages: List<ChatMessage>, messageId: Uuid) = messages
  }
}

data class HeldFailure(val failure: ReplyFailure, val connection: Connection)

sealed interface LiveReply {
  val messageId: Uuid
  val kind: ReplyKind

  data class Writing(override val messageId: Uuid, override val kind: ReplyKind, val arrived: ReplyText) : LiveReply

  data class Failed(
    override val messageId: Uuid,
    override val kind: ReplyKind,
    val failure: ReplyFailure,
    val connection: Connection,
    val logId: Uuid?,
  ) : LiveReply

  data class Unfinished(override val messageId: Uuid, override val kind: ReplyKind, val why: UnfinishedWhy) :
    LiveReply
}

sealed interface LiveImpersonation {
  data class Writing(val arrived: String) : LiveImpersonation

  data class Written(val text: String, val cutOff: UnfinishedWhy?) : LiveImpersonation

  data class Failed(val failure: ReplyFailure, val connection: Connection) : LiveImpersonation
}

sealed interface ReplyDeleteResult {
  data object ReplyRunning : ReplyDeleteResult

  data class Done(val result: ChatDeleteResult) : ReplyDeleteResult
}
