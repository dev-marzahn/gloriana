package dev.marzahn.gloriana.logic.app

class MessagelessFailure internal constructor(
  private val type: String,
  cause: MessagelessFailure?,
) : Exception(null, cause) {
  override fun toString(): String = type
}

internal expect fun Throwable.withoutMessages(): MessagelessFailure
