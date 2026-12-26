package dev.marzahn.gloriana.logic.janitor.signin

import dev.marzahn.gloriana.logic.app.FallbackLog
import kotlinx.coroutines.CancellationException
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
class RetriedRead<T : Any>(private val read: () -> T?) {
  private val failureRecorded = AtomicBoolean(false)

  fun orNull(): T? = runCatching(read).getOrElse { cause ->
    if (cause is CancellationException) throw cause
    if (!failureRecorded.exchange(true)) FallbackLog.record(cause)
    null
  }
}
