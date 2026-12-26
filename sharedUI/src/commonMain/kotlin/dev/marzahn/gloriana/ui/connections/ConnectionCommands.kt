package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionDeleteResult
import dev.marzahn.gloriana.logic.connection.ConnectionDraft
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.ConnectionSaveResult
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.lists.DefaultAndDelete
import dev.marzahn.gloriana.ui.lists.DefaultedLibrary
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.LastDeleted
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.lists.readDeleteImpact
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_made_default_connection
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.resources.snack_saved_not_set_on_chat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

private class ConnectionLibrary(private val repository: ConnectionRepository) : DefaultedLibrary {
  override suspend fun idsInListOrder() = repository.connections().first().map { it.id }

  override suspend fun deleteImpact(id: Uuid) = readDeleteImpact { repository.chatsOnDelete(id) }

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
  private val repository: ConnectionRepository,
  sessions: ConnectionSessions,
  private val outlivingPage: ApplicationScope,
  private val messages: AppMessages,
  private val chats: ChatRepository,
) {
  val deletions = LastDeleted()

  val onStored = DefaultAndDelete(
    ConnectionLibrary(repository),
    sessions.storedWork,
    deletions,
    outlivingPage,
    messages,
    Res.string.snack_made_default_connection,
  )

  val rowWork: Flow<Map<Uuid, ItemWork>> = sessions.storedWork.rowWork

  fun moves(pageScope: CoroutineScope): UserOrderMoves<Connection> =
    UserOrderMoves(pageScope, repository.order, repository.connections(), Connection::id)

  fun saveOutlivingThePage(
    route: ConnectionRoute,
    draft: ConnectionDraft,
    onFinished: suspend (ConnectionSaveResult) -> Unit,
  ) {
    outlivingPage.launch {
      val result = when (route) {
        is ConnectionRoute.Saved -> repository.update(route.id, draft)
        is ConnectionRoute.New -> repository.create(draft)
      }
      onFinished(result)
    }
  }

  suspend fun announceSaved(name: String) = messages.show(AppMessage(getString(Res.string.snack_saved, name)))

  suspend fun finishCreating(afterSave: AfterSave, created: ConnectionRoute.Saved, name: String): PageEvent =
    when (afterSave) {
      AfterSave.OpenIt -> PageEvent.Saved(created).also { announceSaved(name) }
      is AfterSave.UseInChat -> when (chats.change(afterSave.chatId, ChatSettingChange.Connection(created.id))) {
        ChatChangeResult.Changed -> PageEvent.UsedInChat.also { announceSaved(name) }
        ChatChangeResult.ChatGone -> PageEvent.Saved(created).also { announceSaved(name) }
        ChatChangeResult.PickedGone, ChatChangeResult.Failed ->
          PageEvent.Saved(created).also { announceSavedButNotSetOnChat(name) }
      }
    }

  private suspend fun announceSavedButNotSetOnChat(name: String) =
    messages.show(AppMessage(getString(Res.string.snack_saved_not_set_on_chat, name)))
}
