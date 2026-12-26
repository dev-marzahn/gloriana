package dev.marzahn.gloriana.logic.files

import dev.marzahn.gloriana.logic.assets.isStorageFull
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

suspend fun ExportDestination.writeInBackground(
  fileWrites: CoroutineDispatcher = Dispatchers.IO,
  content: (ByteSink) -> Unit,
): ExportWrite = withContext(fileWrites) { write(content) }

fun ByteSink.writeAll(bytes: ByteArray): Unit = write(bytes, 0, bytes.size)

internal fun Throwable.toExportFailure(): ExportFailure =
  if (isStorageFull()) ExportFailure.StorageFull else ExportFailure.CantWrite
