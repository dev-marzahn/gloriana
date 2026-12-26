internal fun <T> reachableFrom(starts: Iterable<T>, next: (T) -> Iterable<T>): Set<T> {
  val reached = starts.toMutableSet()
  val pending = ArrayDeque(reached)
  while (pending.isNotEmpty()) {
    next(pending.removeFirst()).filterTo(pending, reached::add)
  }
  return reached
}
