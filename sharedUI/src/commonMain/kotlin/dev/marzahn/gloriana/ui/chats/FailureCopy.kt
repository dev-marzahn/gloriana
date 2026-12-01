package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.ui.components.textWith
import dev.marzahn.gloriana.ui.connections.HostFailure
import dev.marzahn.gloriana.ui.connections.HostProblem
import dev.marzahn.gloriana.ui.connections.KeyContext
import dev.marzahn.gloriana.ui.connections.Probed
import dev.marzahn.gloriana.ui.connections.Refusal
import dev.marzahn.gloriana.ui.connections.reason
import dev.marzahn.gloriana.ui.connections.refusal
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.continue_failed
import dev.marzahn.gloriana.ui.resources.continue_failed_because
import dev.marzahn.gloriana.ui.resources.host_said
import dev.marzahn.gloriana.ui.resources.impersonate_failed
import dev.marzahn.gloriana.ui.resources.impersonate_failed_because
import dev.marzahn.gloriana.ui.resources.new_swipe_failed
import dev.marzahn.gloriana.ui.resources.new_swipe_failed_because
import dev.marzahn.gloriana.ui.resources.reason_host_error_unknown
import dev.marzahn.gloriana.ui.resources.reason_unexpected
import dev.marzahn.gloriana.ui.resources.reply_failed
import dev.marzahn.gloriana.ui.resources.reply_failed_because
import dev.marzahn.gloriana.ui.resources.reply_reason_key_rejected
import dev.marzahn.gloriana.ui.resources.reply_reason_not_saved
import dev.marzahn.gloriana.ui.resources.reply_reason_storage_full
import dev.marzahn.gloriana.ui.resources.reply_step_after_restart
import dev.marzahn.gloriana.ui.resources.reply_step_bad_address
import dev.marzahn.gloriana.ui.resources.reply_step_gloriana
import dev.marzahn.gloriana.ui.resources.reply_step_headers
import dev.marzahn.gloriana.ui.resources.reply_step_host_error
import dev.marzahn.gloriana.ui.resources.reply_step_local_network
import dev.marzahn.gloriana.ui.resources.reply_step_no_key
import dev.marzahn.gloriana.ui.resources.reply_step_pick_connection
import dev.marzahn.gloriana.ui.resources.reply_step_plain_http
import dev.marzahn.gloriana.ui.resources.reply_step_rate_limited
import dev.marzahn.gloriana.ui.resources.reply_step_replace_key
import dev.marzahn.gloriana.ui.resources.reply_step_storage_full
import dev.marzahn.gloriana.ui.resources.reply_step_stream
import dev.marzahn.gloriana.ui.resources.reply_step_timeout
import dev.marzahn.gloriana.ui.resources.reply_step_unreachable
import dev.marzahn.gloriana.ui.resources.reply_stopped
import dev.marzahn.gloriana.ui.resources.reply_stopped_because
import dev.marzahn.gloriana.ui.resources.two_sentences
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

class FailureCopy(val headline: AnnotatedString, val detail: String, val opensConnection: Boolean)

enum class FailedRequest(internal val failed: StringResource, internal val failedBecause: StringResource) {
  Reply(Res.string.reply_failed, Res.string.reply_failed_because),
  NewSwipe(Res.string.new_swipe_failed, Res.string.new_swipe_failed_because),
  Continue(Res.string.continue_failed, Res.string.continue_failed_because),
  Impersonate(Res.string.impersonate_failed, Res.string.impersonate_failed_because),
}

private class Cause(
  val reason: AnnotatedString,
  val step: StringResource,
  val said: String = "",
  val opensConnection: Boolean = false,
)

@Composable
fun failureCopy(
  failure: ReplyFailure?,
  hadText: Boolean,
  connection: Connection?,
  request: FailedRequest,
): FailureCopy {
  val name = connection?.fields?.name.orEmpty()
  val cause = failure?.let { causeOf(it, connection) }
  val stopped = hadText && request == FailedRequest.Reply
  if (cause == null) {
    val headline = stringResource(if (stopped) Res.string.reply_stopped else request.failed)
    val step = if (connection == null) {
      stringResource(Res.string.reply_step_pick_connection)
    } else {
      stringResource(Res.string.reply_step_after_restart, name)
    }
    return FailureCopy(AnnotatedString(headline), step, opensConnection = false)
  }
  val because = if (stopped) Res.string.reply_stopped_because else request.failedBecause
  val headline = textWith(because, cause.reason)
  val step = stringResource(cause.step, name)
  val detail = if (cause.said.isBlank()) {
    step
  } else {
    stringResource(Res.string.two_sentences, stringResource(Res.string.host_said, cause.said), step)
  }
  return FailureCopy(headline, detail, cause.opensConnection)
}

@Composable
private fun causeOf(failure: ReplyFailure, connection: Connection?): Cause = when (failure) {
  is ReplyFailure.Host -> when (val refused = failure.error.refusal(connection.probed())) {
    is Refusal.Host -> hostCause(refused.failure, connection?.fields?.name.orEmpty())
    is Refusal.Keys, Refusal.Locked -> glorianaCause()
  }
  ReplyFailure.Refused -> plainCause(Res.string.reason_host_error_unknown, Res.string.reply_step_host_error)
  ReplyFailure.GlorianaProblem -> glorianaCause()
  ReplyFailure.NotSaved -> plainCause(Res.string.reply_reason_not_saved, Res.string.reply_step_gloriana)
  ReplyFailure.NotSavedStorageFull ->
    plainCause(Res.string.reply_reason_storage_full, Res.string.reply_step_storage_full)
}

@Composable
private fun plainCause(reason: StringResource, step: StringResource) =
  Cause(AnnotatedString(stringResource(reason)), step)

@Composable
private fun glorianaCause(): Cause = plainCause(Res.string.reason_unexpected, Res.string.reply_step_gloriana)

@Composable
private fun hostCause(failure: HostFailure, connectionName: String): Cause {
  val problem = failure.problem
  val said = if (problem is HostProblem.WithBody) problem.body else ""
  val reason = if (problem is HostProblem.KeyRejected && failure.keys == KeyContext.SavedKey) {
    AnnotatedString(stringResource(Res.string.reply_reason_key_rejected, connectionName, problem.status))
  } else {
    failure.reason()
  }
  return Cause(reason, failure.chatStep(), said, opensConnection = failure.keyToReplace)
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

private fun Connection?.probed(): Probed {
  val keys = when {
    this == null -> KeyContext.NoKey
    key != null -> KeyContext.SavedKey
    headers.isNotEmpty() -> KeyContext.HeadersOnly
    else -> KeyContext.NoKey
  }
  return Probed(keys, this?.fields?.timeoutSeconds ?: 0)
}
