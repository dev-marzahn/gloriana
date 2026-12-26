package dev.marzahn.gloriana.logic.connection.storage

import dev.marzahn.gloriana.logic.settings.ChatsOnDelete
import dev.marzahn.gloriana.logic.settings.LibraryDefault
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.MakeDefaultResult
import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.logic.storage.ChatsUsing
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal class DefaultConnection(
  private val database: GlorianaDatabase,
  settings: LibrarySettings,
  dao: ConnectionDao,
  private val chats: ChatsUsing,
) {
  private val libraryDefault = LibraryDefault(database, settings, DefaultConnectionSetting, dao)

  fun observe(): Flow<Uuid?> = libraryDefault.observe()

  suspend fun make(id: Uuid): MakeDefaultResult = libraryDefault.make(id)

  suspend fun claimIfUnset(id: Uuid) = libraryDefault.setIfUnset { id }

  suspend fun chatsOnDelete(id: Uuid): ChatsOnDelete =
    libraryDefault.chatsOnDelete(id, chats, ChatSetting.Connection)

  suspend fun moveChatsOffDeleted(id: Uuid): Uuid? = database.writeTransaction {
    libraryDefault.leaving(id).also { replacement -> chats.move(ChatSetting.Connection, id, to = replacement) }
  }
}
