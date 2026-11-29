package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.logic.storage.ChatsUsing
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

enum class DefaultedDeleteResult {
  Deleted,
  IsDefault,
  ChatsHaveNoDefault,
  Gone,
  Failed,
}

internal interface ShippedRows {
  suspend fun insertShipped(): Uuid

  suspend fun removeAfterChatsMoved(id: Uuid)
}

internal class ShippedDefault(
  private val database: GlorianaDatabase,
  private val default: LibraryDefault,
  private val rows: LibraryRows,
  private val shipped: ShippedRows,
  private val chats: ChatsUsing,
  private val chatSetting: ChatSetting.EveryChatHasOne,
) {
  fun observeUnsetUntilShipped(): Flow<Uuid?> = default.observe()

  suspend fun chatsOnDelete(id: Uuid): ChatsOnDelete =
    default.chatsOnDelete(id) { chats.count(chatSetting, id) }

  suspend fun make(id: Uuid): MakeDefaultResult = default.make(id)

  suspend fun ensureShipped() = default.setIfUnset(shipped::insertShipped)

  suspend fun deleteUnlessDefault(id: Uuid): DefaultedDeleteResult = database.writeTransaction {
    val current = default.current()
    when {
      !rows.exists(id) -> DefaultedDeleteResult.Gone
      current == id -> DefaultedDeleteResult.IsDefault
      current != null -> {
        chats.move(chatSetting, from = id, to = current)
        removed(id)
      }
      chats.count(chatSetting, id) == 0 -> removed(id)
      else -> DefaultedDeleteResult.ChatsHaveNoDefault
    }
  }

  private suspend fun removed(id: Uuid): DefaultedDeleteResult {
    shipped.removeAfterChatsMoved(id)
    return DefaultedDeleteResult.Deleted
  }
}
