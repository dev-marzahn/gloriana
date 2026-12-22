package dev.marzahn.gloriana.logic.files

import java.io.InputStream

internal abstract class ChunkedInputStream : InputStream() {
  private val single = ByteArray(1)

  override fun read(): Int = if (read(single, 0, 1) == -1) -1 else single[0].toUByte().toInt()

  abstract override fun read(b: ByteArray, off: Int, len: Int): Int
}
