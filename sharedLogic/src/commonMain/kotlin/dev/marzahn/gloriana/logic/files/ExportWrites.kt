package dev.marzahn.gloriana.logic.files

import dev.marzahn.gloriana.logic.assets.isStorageFull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

suspend fun ExportDestination.writeOnIo(content: (ByteSink) -> Unit): ExportWrite =
  withContext(Dispatchers.IO) { write(content) }

fun ByteSink.writeAll(bytes: ByteArray): Unit = write(bytes, 0, bytes.size)

internal fun Throwable.toExportFailure(): ExportFailure =
  if (isStorageFull()) ExportFailure.StorageFull else ExportFailure.CantWrite
