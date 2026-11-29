package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.connection.ChatsOnDelete
import dev.marzahn.gloriana.logic.connection.ConnectionDeleteResult
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.lists.DefaultAndDelete
import dev.marzahn.gloriana.ui.lists.DefaultedLibrary
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.LastDeleted
import dev.marzahn.gloriana.ui.lists.readDeleteImpact
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_made_default_connection
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.resources.snack_saved_not_set_on_chat
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

private class ConnectionLibrary(private val repository: ConnectionRepository) : DefaultedLibrary {
  override suspend fun idsInListOrder() = repository.connections().first().map { it.id }

  override suspend fun deleteImpact(id: Uuid): DeleteImpact =
    readDeleteImpact({ repository.chatsOnDelete(id) }, ChatsOnDelete::chats) { onDelete ->
      DeleteImpact.MovesChats(onDelete.chats, movingTo = onDelete.movingTo)
    }

  override suspend fun makeDefault(id: Uuid) = repository.makeDefault(id)

  override suspend fun delete(id: Uuid): NotDeleted? = when (repository.delete(id)) {
    ConnectionDeleteResult.Deleted,
    ConnectionDeleteResult.DeletedKeyLeftForNextStart,
    ConnectionDeleteResult.Gone,
    -> null
    ConnectionDeleteResult.Failed -> NotDeleted.Failed
  }
}

class ConnectionCommands(
  repository: ConnectionRepository,
  sessions: ConnectionSessions,
  scope: ApplicationScope,
  private val messages: AppMessages,
) {
  val deletions = LastDeleted()

  val onStored = DefaultAndDelete(
    ConnectionLibrary(repository),
    sessions.storedWork,
    deletions,
    scope,
    messages,
    Res.string.snack_made_default_connection,
  )

  suspend fun saved(name: String) = messages.show(AppMessage(getString(Res.string.snack_saved, name)))

  suspend fun savedButNotSetOnChat(name: String) =
    messages.show(AppMessage(getString(Res.string.snack_saved_not_set_on_chat, name)))
}
