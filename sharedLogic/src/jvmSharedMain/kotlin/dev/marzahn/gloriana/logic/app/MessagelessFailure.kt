package dev.marzahn.gloriana.logic.app

private const val CAUSES_KEPT = 8

internal actual fun Throwable.withoutMessages(): Throwable = withoutMessages(CAUSES_KEPT)

private fun Throwable.withoutMessages(causesLeft: Int): MessagelessFailure =
  MessagelessFailure(this, cause?.takeIf { causesLeft > 0 }?.withoutMessages(causesLeft - 1))

private class MessagelessFailure(failure: Throwable, cause: Throwable?) : Exception(null, cause) {
  private val type = failure.javaClass.name

  init {
    stackTrace = failure.stackTrace
  }

  override fun toString(): String = type
}
