package dev.marzahn.gloriana.logic.app

import kotlinx.coroutines.CancellationException

fun <T> fallingBackTo(fallback: T, work: () -> T): T = runCatching(work).getOrElse { cause ->
  if (cause is CancellationException) throw cause
  FallbackLog.record(cause)
  fallback
}
