package dev.marzahn.gloriana.logic.app

internal fun Throwable.causeChain(): List<Throwable> {
  val seen = mutableSetOf<Throwable>()
  return generateSequence(this) { it.cause }.takeWhile(seen::add).toList()
}
