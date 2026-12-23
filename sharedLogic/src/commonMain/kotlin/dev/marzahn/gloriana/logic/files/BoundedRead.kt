package dev.marzahn.gloriana.logic.files

import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readBuffer
import kotlinx.io.Buffer

internal suspend fun ByteReadChannel.readAtMost(bytes: Long): Buffer {
  val read = readBuffer(bytes)
  val endedBeforeTheLimit = read.size < bytes
  if (endedBeforeTheLimit) closedCause?.let { throw it }
  return read
}
