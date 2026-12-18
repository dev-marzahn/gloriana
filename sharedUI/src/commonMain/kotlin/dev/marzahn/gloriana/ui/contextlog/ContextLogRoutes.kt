package dev.marzahn.gloriana.ui.contextlog

import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.context_logs
import dev.marzahn.gloriana.ui.resources.summary_title
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import kotlin.uuid.Uuid

@Serializable
data class ContextLogsRoute(val chatId: Uuid) : FullWidthDetailRoute

enum class LogOpenedFrom(internal val backTo: StringResource) {
  ContextLogs(Res.string.context_logs),
  Chat(Res.string.back_to_chat),
  Summary(Res.string.summary_title),
}

@Serializable
data class ContextLogRoute(val chatId: Uuid, val logId: Uuid, val openedFrom: LogOpenedFrom) : FullWidthDetailRoute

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
