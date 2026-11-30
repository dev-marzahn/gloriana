package dev.marzahn.gloriana.logic.connection.storage

import dev.marzahn.gloriana.logic.settings.ChatsOnDelete
import dev.marzahn.gloriana.logic.settings.LibraryDefault
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.MakeDefaultResult
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal class DefaultConnection(database: GlorianaDatabase, settings: LibrarySettings, dao: ConnectionDao) {
  private val default = LibraryDefault(database, settings, DefaultConnectionSetting, dao)

  fun observe(): Flow<Uuid?> = default.observe()

  suspend fun make(id: Uuid): MakeDefaultResult = default.make(id)

  suspend fun claimIfUnset(id: Uuid) = default.setIfUnset { id }

  suspend fun chatsOnDelete(id: Uuid, count: suspend () -> Int): ChatsOnDelete = default.chatsOnDelete(id, count)

  suspend fun leaving(id: Uuid): Uuid? = default.leaving(id)
}
