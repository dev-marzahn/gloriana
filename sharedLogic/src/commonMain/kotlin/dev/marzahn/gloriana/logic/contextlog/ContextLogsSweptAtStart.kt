package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.storage.DatabaseOpenedAtStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

class ContextLogsSweptAtStart internal constructor(
  logs: ContextLogs,
  chats: ChatRepository,
  library: DatabaseOpenedAtStart,
  scope: ApplicationScope,
) {
  val swept: Deferred<Unit> = scope.async {
    library.opened.await()
    logs.keepOnlyLogsOf(chats::ids)
  }
}
