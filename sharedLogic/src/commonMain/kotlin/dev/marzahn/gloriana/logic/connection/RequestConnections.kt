package dev.marzahn.gloriana.logic.connection

import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.SecretsOpening
import dev.marzahn.gloriana.logic.connection.api.openSecrets
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.uuid.Uuid

internal class RequestConnection(val connection: Connection, val factor: TokenFactor)

internal sealed interface RequestConnectionRead {
  class Readable(val chosen: RequestConnection) : RequestConnectionRead

  data object Unreadable : RequestConnectionRead

  data object Gone : RequestConnectionRead
}

internal class RequestConnections(
  private val connections: ConnectionRepository,
  private val tokenFactors: ConnectionTokenFactors,
  private val vault: KeyVault,
) {
  suspend fun read(id: Uuid): RequestConnectionRead = when (val read = connections.read(id)) {
    ConnectionRead.Gone -> RequestConnectionRead.Gone
    ConnectionRead.Unreadable -> RequestConnectionRead.Unreadable
    is ConnectionRead.Readable ->
      RequestConnectionRead.Readable(requestConnection(read.connection, tokenFactors.factor(read.connection.id)))
  }

  fun observe(id: Uuid): Flow<RequestConnection?> =
    combine(connections.connection(id), tokenFactors.observeFactor(id)) { connection, factor ->
      connection?.let { requestConnection(it, factor) }
    }

  suspend fun keyRefusal(connection: Connection): ModelApiError? =
    (vault.openSecrets(connection.secretSources()) as? SecretsOpening.Refused)?.error

  private fun requestConnection(connection: Connection, calibrated: TokenFactor?) =
    RequestConnection(connection, calibrated ?: TokenFactor.Neutral)
}
