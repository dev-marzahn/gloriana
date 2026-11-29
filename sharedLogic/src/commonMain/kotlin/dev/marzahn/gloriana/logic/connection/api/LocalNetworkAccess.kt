package dev.marzahn.gloriana.logic.connection.api

interface LocalNetworkAccess {
  fun granted(): Boolean

  suspend fun request(): Boolean
}

object OpenLocalNetwork : LocalNetworkAccess {
  override fun granted(): Boolean = true

  override suspend fun request(): Boolean = true
}
