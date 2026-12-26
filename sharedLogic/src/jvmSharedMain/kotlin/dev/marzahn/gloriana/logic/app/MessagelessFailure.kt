package dev.marzahn.gloriana.logic.app

import java.util.Collections
import java.util.IdentityHashMap

internal actual fun Throwable.withoutMessages(): MessagelessFailure =
  withoutMessages(copied = Collections.newSetFromMap(IdentityHashMap()))

private fun Throwable.withoutMessages(copied: MutableSet<Throwable>): MessagelessFailure {
  copied += this
  val messageless = MessagelessFailure(javaClass.name, cause?.takeIf { it !in copied }?.withoutMessages(copied))
  messageless.stackTrace = stackTrace
  for (failure in suppressedExceptions) {
    if (failure !in copied) messageless.addSuppressed(failure.withoutMessages(copied))
  }
  return messageless
}
