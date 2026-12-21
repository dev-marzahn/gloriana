package dev.marzahn.gloriana.logic.files

import java.nio.ByteBuffer
import java.nio.channels.FileChannel

internal class FileChannelByteSource(
  private val channel: FileChannel,
  override val size: Long,
  private val onClose: () -> Unit = channel::close,
) : SeekableByteSource {
  override fun readAt(position: Long, into: ByteArray, offset: Int, length: Int): Int =
    channel.read(ByteBuffer.wrap(into, offset, length), position)

  override fun close() = onClose()
}
