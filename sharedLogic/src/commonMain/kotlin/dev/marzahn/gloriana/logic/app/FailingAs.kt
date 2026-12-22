package dev.marzahn.gloriana.logic.app

import dev.marzahn.gloriana.logic.assets.isStorageFull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

suspend fun <T> failingAs(failed: T, work: suspend () -> T): T = failingAs(recordingCause { failed }, work)

suspend fun <T> failingAs(failed: T, storageFull: T, work: suspend () -> T): T =
  failingAs(recordingCause { if (it.isStorageFull()) storageFull else failed }, work)

fun <T> recordingCause(fallback: (Exception) -> T): (Exception) -> T = { cause ->
  FallbackLog.record(cause)
  fallback(cause)
}

@Suppress("TooGenericExceptionCaught")
suspend fun <T> failingAs(failed: (Exception) -> T, work: suspend () -> T): T = try {
  work()
} catch (cancelled: CancellationException) {
  throw cancelled
} catch (error: Exception) {
  failed(error)
}

fun <T> Flow<T>.fallingBackTo(fallback: T): Flow<T> = catch { cause ->
  if (cause !is Exception || cause is CancellationException) throw cause
  FallbackLog.record(cause)
  emit(fallback)
}
