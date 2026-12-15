package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.files.ByteSource
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile

private const val SNIFF_BYTES = 64
private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
private val ZIP_LOCAL_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
private val ZIP_EMPTY_MAGIC = byteArrayOf(0x50, 0x4B, 0x05, 0x06)
private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

internal enum class SniffedKind {
  Unavailable,
  Png,
  Zip,
  Json,
  Other,
}

internal fun sniffFileKind(file: PickedFile): SniffedKind {
  val opened = file.open() as? OpenedFile.Opened ?: return SniffedKind.Unavailable
  val header = opened.source.use { readHeaderBytes(it) }
  return when {
    header.startsWithBytes(PNG_MAGIC) -> SniffedKind.Png
    header.startsWithBytes(ZIP_LOCAL_MAGIC) || header.startsWithBytes(ZIP_EMPTY_MAGIC) -> SniffedKind.Zip
    startsLikeJson(header) -> SniffedKind.Json
    else -> SniffedKind.Other
  }
}

private fun readHeaderBytes(source: ByteSource): ByteArray {
  val buffer = ByteArray(SNIFF_BYTES)
  var total = 0
  while (total < SNIFF_BYTES) {
    val count = source.read(buffer, total, SNIFF_BYTES - total)
    if (count <= 0) break
    total += count
  }
  return if (total == SNIFF_BYTES) buffer else buffer.copyOf(total)
}

private fun ByteArray.startsWithBytes(prefix: ByteArray): Boolean =
  size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

private fun startsLikeJson(bytes: ByteArray): Boolean {
  var index = if (bytes.startsWithBytes(UTF8_BOM)) UTF8_BOM.size else 0
  while (index < bytes.size && bytes[index].toInt().toChar().isWhitespace()) {
    index++
  }
  val first = bytes.getOrNull(index)
  return first == '{'.code.toByte() || first == '['.code.toByte()
}
