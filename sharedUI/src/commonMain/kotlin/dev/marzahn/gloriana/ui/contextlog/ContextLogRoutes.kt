package dev.marzahn.gloriana.ui.contextlog

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class ContextLogsRoute(val chatId: Uuid) : NavKey

@Serializable
data class ContextLogRoute(val chatId: Uuid, val logId: Uuid) : NavKey

fun ShellNavigator.openContextLogs(chatId: Uuid) {
  push(ContextLogsRoute(chatId), Destination.Chats)
}

fun ShellNavigator.openContextLog(route: ContextLogRoute) {
  push(route, Destination.Chats)
}

fun ShellNavigator.showLogsKept(gone: ContextLogRoute) {
  val logs = ContextLogsRoute(gone.chatId)
  if (logs in stack(Destination.Chats)) {
    closeWithoutAsking(Destination.Chats, gone)
  } else {
    replaceWithoutAsking(Destination.Chats, shown = gone, with = logs)
  }
}
