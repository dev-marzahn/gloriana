package dev.marzahn.gloriana.logic.connection

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.connection.storage.ConnectionDao
import dev.marzahn.gloriana.logic.connection.storage.ConnectionWrites
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlin.uuid.Uuid

class ConnectionTokenFactors internal constructor(
  private val dao: ConnectionDao,
  private val writes: ConnectionWrites,
) {
  suspend fun factor(id: Uuid): TokenFactor? = dao.storedTokenFactor(id)?.factor

  suspend fun calibrate(id: Uuid, used: TokenFactor, sent: TokenCount, reported: Long): TokenFactorUpdate =
    failingAs(TokenFactorUpdate::Failed) { writes.calibrateTokenFactor(id, used, sent, reported) }
}
