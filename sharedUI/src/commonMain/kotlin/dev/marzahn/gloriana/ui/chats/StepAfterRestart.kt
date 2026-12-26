package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.reply_step_after_restart
import dev.marzahn.gloriana.ui.resources.reply_step_pick_connection
import dev.marzahn.gloriana.ui.resources.reply_stopped
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal sealed interface StepAfterRestart {
  data object CheckTheChatsConnection : StepAfterRestart

  class Fixed(val step: StringResource) : StepAfterRestart
}

@Composable
fun restartCopy(
  connection: Connection?,
  hadText: Boolean,
  request: FailedRequest,
): FailureCopy {
  val stopped = hadText && request == FailedRequest.Reply
  val headline = stringResource(if (stopped) Res.string.reply_stopped else request.failed)
  val step = when (val step = request.stepAfterRestart) {
    is StepAfterRestart.Fixed -> stringResource(step.step)
    StepAfterRestart.CheckTheChatsConnection -> checkConnectionStep(connection)
  }
  return FailureCopy(AnnotatedString(headline), said = null, step, opensConnection = false)
}

@Composable
private fun checkConnectionStep(connection: Connection?): String =
  if (connection == null) {
    stringResource(Res.string.reply_step_pick_connection)
  } else {
    stringResource(Res.string.reply_step_after_restart, connection.fields.name)
  }
