package dev.marzahn.gloriana.ui.messages

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

class MessageAction(val label: String, val perform: (ShellNavigator) -> Unit)

class AppMessage(val text: String, val action: MessageAction? = null) {
  internal val dismissed = CompletableDeferred<Unit>()

  fun dismiss() {
    dismissed.complete(Unit)
  }
}

class AppMessages {
  private val queue = Channel<AppMessage>(Channel.UNLIMITED)

  val messages: Flow<AppMessage> = queue.receiveAsFlow()

  fun show(message: AppMessage) {
    queue.trySend(message)
  }
}

suspend fun SnackbarHostState.show(
  message: AppMessage,
  navigator: ShellNavigator,
  onShown: () -> Unit = {},
) {
  val duration = if (message.action == null) SnackbarDuration.Short else SnackbarDuration.Long
  if (message.dismissed.isCompleted) return
  val result = coroutineScope {
    val showing = async(start = CoroutineStart.UNDISPATCHED) {
      showSnackbar(message.text, message.action?.label, duration = duration)
    }
    select {
      message.dismissed.onAwait {
        showing.cancel()
        SnackbarResult.Dismissed
      }
      showing.onAwait { it }
    }
  }
  onShown()
  if (result == SnackbarResult.ActionPerformed) message.action?.perform(navigator)
}
