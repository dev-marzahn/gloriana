package dev.marzahn.gloriana.logic.connection

import dev.marzahn.gloriana.logic.connection.storage.ConnectionDao
import dev.marzahn.gloriana.logic.connection.storage.DefaultConnection
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

class ConnectionLookup internal constructor(private val dao: ConnectionDao, private val default: DefaultConnection) {
  suspend fun exists(id: Uuid): Boolean = dao.exists(id)

  fun default(): Flow<Uuid?> = default.observe()
}
