package dev.marzahn.gloriana.ui.testing

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

internal suspend fun <T> onWorkerThread(
  workers: CoroutineDispatcher = Dispatchers.IO,
  block: suspend CoroutineScope.() -> T,
): T = withContext(workers, block)

internal fun <T> CoroutineScope.asyncOnWorkerThread(
  workers: CoroutineDispatcher = Dispatchers.IO,
  block: suspend CoroutineScope.() -> T,
): Deferred<T> = async(workers, block = block)
