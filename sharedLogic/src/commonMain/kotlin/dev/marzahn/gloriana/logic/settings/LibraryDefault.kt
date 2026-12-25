package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.logic.storage.ChatsUsing
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.readTransaction
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.uuid.Uuid

enum class MakeDefaultResult {
  Made,
  Gone,
  Failed,
}

internal interface LibraryRows {
  fun observeIds(): Flow<List<Uuid>>

  suspend fun exists(id: Uuid): Boolean

  suspend fun name(id: Uuid): String?
}

internal class LibraryDefault(
  private val database: GlorianaDatabase,
  private val settings: LibrarySettings,
  private val setting: LibrarySetting<Uuid>,
  private val rows: LibraryRows,
) {
  fun observe(): Flow<Uuid?> =
    combine(settings.observe(setting), rows.observeIds()) { named, stored -> named?.takeIf { it in stored } }

  suspend fun chatsOnDelete(id: Uuid, chats: ChatsUsing, chatSetting: ChatSetting): ChatsOnDelete =
    database.readTransaction {
      when (val count = chats.count(chatSetting, id)) {
        0 -> ChatsOnDelete.None
        else -> current()?.takeIf { it != id }?.let { rows.name(it) }
          ?.let { ChatsOnDelete.MoveTo(count, it) }
          ?: ChatsOnDelete.NoOtherDefault(count)
      }
    }

  suspend fun make(id: Uuid): MakeDefaultResult = database.writeTransaction {
    if (rows.exists(id)) {
      settings.write(setting, id)
      MakeDefaultResult.Made
    } else {
      MakeDefaultResult.Gone
    }
  }

  suspend fun setIfUnset(id: suspend () -> Uuid) {
    database.writeTransaction { if (current() == null) settings.write(setting, id()) }
  }

  suspend fun leaving(id: Uuid): Uuid? = database.writeTransaction {
    val current = current()
    if (current == id) settings.write(setting, null)
    current?.takeIf { it != id }
  }

  suspend fun current(): Uuid? = settings.read(setting)?.takeIf { rows.exists(it) }
}
