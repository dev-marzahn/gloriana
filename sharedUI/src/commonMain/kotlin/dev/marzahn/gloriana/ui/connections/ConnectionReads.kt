package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.logic.connection.SummaryConnectionUse
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.state.DefaultMarked
import dev.marzahn.gloriana.ui.state.defaultIdsOf
import dev.marzahn.gloriana.ui.state.markedDefaultWhen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.uuid.Uuid

internal class ShownConnection(
  val connection: Connection?,
  val isDefault: Boolean,
  val showDefaultMark: Boolean,
  val summaries: SummariesOnDelete,
)

class ConnectionReads(private val repository: ConnectionRepository, private val lookup: ConnectionLookup) {
  fun all(): Flow<List<Connection>> = repository.connections()

  fun defaultId(): Flow<Uuid?> = lookup.default()

  fun summaryUse(): Flow<SummaryConnectionUse> = repository.summaryConnectionUse()

  fun default(): Flow<DefaultMarked<Connection>?> = combine(all(), defaultId()) { connections, defaultId ->
    val markedId = connections.markedDefaultId(defaultId, Connection::id) { it.fields.name }
    connections.firstOrNull { it.id == defaultId }
      ?.let { DefaultMarked(it, isDefault = true, showDefaultMark = it.id == markedId) }
  }

  internal fun shown(id: Uuid): Flow<ShownConnection?> {
    val defaults = defaultIdsOf(all(), defaultId(), Connection::id) { it.fields.name }
    return combine(repository.connection(id).markedDefaultWhen(id, defaults), summaryUse()) { saved, use ->
      saved?.let { ShownConnection(it.row, it.isDefault, it.showDefaultMark, use.onDelete(it.row.id)) }
    }
  }
}
