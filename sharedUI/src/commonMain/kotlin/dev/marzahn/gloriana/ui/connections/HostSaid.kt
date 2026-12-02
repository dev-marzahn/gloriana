package dev.marzahn.gloriana.ui.connections

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.host_said
import dev.marzahn.gloriana.ui.resources.host_said_closed
import org.jetbrains.compose.resources.stringResource

private val SentenceEnds = setOf('.', '!', '?', '…')

@Composable
fun hostSaid(message: String): String {
  val wording = if (message.lastOrNull() in SentenceEnds) Res.string.host_said_closed else Res.string.host_said
  return stringResource(wording, message)
}
