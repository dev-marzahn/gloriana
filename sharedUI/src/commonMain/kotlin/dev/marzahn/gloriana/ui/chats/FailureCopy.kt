package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.ui.components.textWith
import dev.marzahn.gloriana.ui.connections.HostFailure
import dev.marzahn.gloriana.ui.connections.HostProblem
import dev.marzahn.gloriana.ui.connections.KeyContext
import dev.marzahn.gloriana.ui.connections.Probed
import dev.marzahn.gloriana.ui.connections.Refusal
import dev.marzahn.gloriana.ui.connections.hostSaid
import dev.marzahn.gloriana.ui.connections.reason
import dev.marzahn.gloriana.ui.connections.refusal
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.continue_failed
import dev.marzahn.gloriana.ui.resources.continue_failed_because
import dev.marzahn.gloriana.ui.resources.impersonate_failed
import dev.marzahn.gloriana.ui.resources.impersonate_failed_because
import dev.marzahn.gloriana.ui.resources.improve_writing_failed
import dev.marzahn.gloriana.ui.resources.improve_writing_failed_because
import dev.marzahn.gloriana.ui.resources.improve_writing_reason_too_long
import dev.marzahn.gloriana.ui.resources.improve_writing_step_after_restart
import dev.marzahn.gloriana.ui.resources.improve_writing_step_too_long
import dev.marzahn.gloriana.ui.resources.new_swipe_failed
import dev.marzahn.gloriana.ui.resources.new_swipe_failed_because
import dev.marzahn.gloriana.ui.resources.reason_host_error_unknown
import dev.marzahn.gloriana.ui.resources.reason_unexpected
import dev.marzahn.gloriana.ui.resources.reply_failed
import dev.marzahn.gloriana.ui.resources.reply_failed_because
import dev.marzahn.gloriana.ui.resources.reply_reason_ended_early
import dev.marzahn.gloriana.ui.resources.reply_reason_key_rejected
import dev.marzahn.gloriana.ui.resources.reply_reason_not_saved
import dev.marzahn.gloriana.ui.resources.reply_reason_storage_full
import dev.marzahn.gloriana.ui.resources.reply_step_bad_address
import dev.marzahn.gloriana.ui.resources.reply_step_ended_early
import dev.marzahn.gloriana.ui.resources.reply_step_gloriana
import dev.marzahn.gloriana.ui.resources.reply_step_headers
import dev.marzahn.gloriana.ui.resources.reply_step_host_error
import dev.marzahn.gloriana.ui.resources.reply_step_local_network
import dev.marzahn.gloriana.ui.resources.reply_step_no_key
import dev.marzahn.gloriana.ui.resources.reply_step_plain_http
import dev.marzahn.gloriana.ui.resources.reply_step_rate_limited
import dev.marzahn.gloriana.ui.resources.reply_step_replace_key
import dev.marzahn.gloriana.ui.resources.reply_step_storage_full
import dev.marzahn.gloriana.ui.resources.reply_step_stream
import dev.marzahn.gloriana.ui.resources.reply_step_timeout
import dev.marzahn.gloriana.ui.resources.reply_step_unreachable
import dev.marzahn.gloriana.ui.resources.reply_stopped_because
import dev.marzahn.gloriana.ui.resources.summary_failed
import dev.marzahn.gloriana.ui.resources.summary_failed_because
import dev.marzahn.gloriana.ui.resources.summary_reason_background_timeout
import dev.marzahn.gloriana.ui.resources.summary_reason_connection_unreadable
import dev.marzahn.gloriana.ui.resources.summary_reason_refused
import dev.marzahn.gloriana.ui.resources.summary_reason_too_long
import dev.marzahn.gloriana.ui.resources.summary_step_after_restart
import dev.marzahn.gloriana.ui.resources.summary_step_refused
import dev.marzahn.gloriana.ui.resources.summary_step_too_long
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

class FailureCopy(
  val headline: AnnotatedString,
  val said: String?,
  val step: String,
  val opensConnection: Boolean,
)

internal class FixedWords(val reason: StringResource, val step: StringResource)

private val HostErrorWords = FixedWords(Res.string.reason_host_error_unknown, Res.string.reply_step_host_error)
private val GlorianaProblemWords = FixedWords(Res.string.reason_unexpected, Res.string.reply_step_gloriana)

enum class FailedRequest(
  internal val failed: StringResource,
  internal val failedBecause: StringResource,
  internal val refused: FixedWords = HostErrorWords,
  internal val keysNotOpened: FixedWords = GlorianaProblemWords,
  internal val stepAfterRestart: StepAfterRestart = StepAfterRestart.CheckTheChatsConnection,
) {
  Reply(Res.string.reply_failed, Res.string.reply_failed_because),
  NewSwipe(Res.string.new_swipe_failed, Res.string.new_swipe_failed_because),
  Continue(Res.string.continue_failed, Res.string.continue_failed_because),
  Impersonate(Res.string.impersonate_failed, Res.string.impersonate_failed_because),
  ImproveWriting(
    Res.string.improve_writing_failed,
    Res.string.improve_writing_failed_because,
    stepAfterRestart = StepAfterRestart.Fixed(Res.string.improve_writing_step_after_restart),
  ),
  Summarisation(
    Res.string.summary_failed,
    Res.string.summary_failed_because,
    refused = FixedWords(Res.string.summary_reason_refused, Res.string.summary_step_refused),
    keysNotOpened = FixedWords(Res.string.summary_reason_connection_unreadable, Res.string.reply_step_gloriana),
    stepAfterRestart = StepAfterRestart.Fixed(Res.string.summary_step_after_restart),
  ),
}

private class Cause(
  val reason: AnnotatedString,
  val step: StringResource,
  val said: String? = null,
  val opensConnection: Boolean = false,
)

@Composable
fun failureCopy(
  failure: ReplyFailure,
  connection: Connection,
  hadText: Boolean,
  request: FailedRequest,
): FailureCopy {
  val stopped = hadText && request == FailedRequest.Reply
  val name = connection.fields.name
  val cause = causeOf(failure, connection, request)
  val because = if (stopped) Res.string.reply_stopped_because else request.failedBecause
  val said = cause.said?.let { hostSaid(it) }
  return FailureCopy(textWith(because, cause.reason), said, stringResource(cause.step, name), cause.opensConnection)
}

@Composable
internal fun FailureReason.copy(hadText: Boolean, currentConnection: Connection?, request: FailedRequest): FailureCopy =
  when (this) {
    is FailureReason.Known -> failureCopy(failure, connection, hadText, request)
    FailureReason.AfterRestart -> restartCopy(currentConnection, hadText, request)
  }

@Composable
private fun causeOf(failure: ReplyFailure, connection: Connection, request: FailedRequest): Cause = when (failure) {
  is ReplyFailure.Host -> when (val refused = failure.error.refusal(connection.probed())) {
    is Refusal.Host -> with(refused.failure) {
      Cause(chatReason(connection.fields.name), chatStep(), problem.said, keyToReplace)
    }
    is Refusal.Keys, Refusal.Locked -> fixedCause(request.keysNotOpened)
  }
  ReplyFailure.Refused -> fixedCause(request.refused)
  ReplyFailure.SummaryTooLong -> plainCause(Res.string.summary_reason_too_long, Res.string.summary_step_too_long)
  ReplyFailure.WritingTooLong ->
    plainCause(Res.string.improve_writing_reason_too_long, Res.string.improve_writing_step_too_long)
  ReplyFailure.EndedEarly -> plainCause(Res.string.reply_reason_ended_early, Res.string.reply_step_ended_early)
  ReplyFailure.GlorianaProblem -> fixedCause(GlorianaProblemWords)
  ReplyFailure.NotSaved -> plainCause(Res.string.reply_reason_not_saved, Res.string.reply_step_gloriana)
  ReplyFailure.NotSavedStorageFull ->
    plainCause(Res.string.reply_reason_storage_full, Res.string.reply_step_storage_full)
}

@Composable
private fun plainCause(reason: StringResource, step: StringResource) =
  Cause(AnnotatedString(stringResource(reason)), step)

@Composable
private fun fixedCause(words: FixedWords) = plainCause(words.reason, words.step)

@Composable
internal fun HostFailure.chatReason(connectionName: String): AnnotatedString {
  val problem = this.problem
  return if (problem is HostProblem.KeyRejected && keys == KeyContext.SavedKey) {
    AnnotatedString(stringResource(Res.string.reply_reason_key_rejected, connectionName, problem.status))
  } else {
    reason()
  }
}

private val HostFailure.keyToReplace: Boolean
  get() = problem is HostProblem.KeyRejected && (keys == KeyContext.SavedKey || keys == KeyContext.TypedKey)

private fun HostFailure.chatStep(): StringResource = when (problem) {
  HostProblem.Unreachable -> Res.string.reply_step_unreachable
  is HostProblem.Timeout -> Res.string.reply_step_timeout
  is HostProblem.KeyRejected -> keys.rejectedChatStep()
  is HostProblem.RateLimited -> Res.string.reply_step_rate_limited
  is HostProblem.HostError -> Res.string.reply_step_host_error
  HostProblem.PlainHttpToPublicHost -> Res.string.reply_step_plain_http
  HostProblem.LocalNetworkDenied -> Res.string.reply_step_local_network
  HostProblem.BadAddress -> Res.string.reply_step_bad_address
  HostProblem.BadHeader -> Res.string.reply_step_headers
  HostProblem.StreamNotBoolean -> Res.string.reply_step_stream
  HostProblem.Unexpected -> Res.string.reply_step_gloriana
}

private fun KeyContext.rejectedChatStep(): StringResource = when (this) {
  KeyContext.SavedKey, KeyContext.TypedKey -> Res.string.reply_step_replace_key
  KeyContext.HeadersOnly -> Res.string.reply_step_headers
  KeyContext.NoKey -> Res.string.reply_step_no_key
}

internal val SummaryFailure.logId: Uuid?
  get() = (this as? SummaryFailure.RequestFailed)?.logId

@Composable
internal fun summaryFailureReason(failure: SummaryFailure): AnnotatedString? = when (failure) {
  SummaryFailure.NoConnection, SummaryFailure.Interrupted, SummaryFailure.Restored -> null
  SummaryFailure.ConnectionUnreadable ->
    AnnotatedString(stringResource(Res.string.summary_reason_connection_unreadable))
  SummaryFailure.BackgroundTimeRanOut -> AnnotatedString(stringResource(Res.string.summary_reason_background_timeout))
  SummaryFailure.StorageFull -> AnnotatedString(stringResource(Res.string.reply_reason_storage_full))
  SummaryFailure.Failed -> AnnotatedString(stringResource(Res.string.reason_unexpected))
  is SummaryFailure.CutOff -> AnnotatedString(stringResource(Res.string.summary_reason_too_long))
  is SummaryFailure.RequestFailed -> causeOf(failure.why, failure.connection, FailedRequest.Summarisation).reason
}

internal fun Connection.probed(): Probed {
  val keys = when {
    key != null -> KeyContext.SavedKey
    headers.isNotEmpty() -> KeyContext.HeadersOnly
    else -> KeyContext.NoKey
  }
  return Probed(keys, fields.timeoutSeconds)
}
