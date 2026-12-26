package dev.marzahn.gloriana.logic.tavo.objectbox

import dev.marzahn.gloriana.logic.tavo.CorruptObjectBoxException

private const val MIN_VTABLE_BYTES = 4
private const val U16_BYTES = 2
private const val U32_BYTES = 4
private const val I64_BYTES = 8
private const val DECODES_PER_STORED_BYTE = 4L
private const val SPARE_DECODED_BYTES = 4096L

internal class FlatBufferTable private constructor(
  private val value: StoredValue,
  private val tablePos: Int,
  private val vtablePos: Int,
  private val vtableSize: Int,
) {
  private val bytes = value.bytes

  fun bool(voff: Int, default: Boolean = false): Boolean =
    fieldPos(voff, 1)?.let { bytes[it] != 0.toByte() } ?: default

  fun u16(voff: Int, default: Int = 0): Int =
    fieldPos(voff, U16_BYTES)?.let { bytes.u16(it) } ?: default

  fun u32(voff: Int, default: Int = 0): Int =
    fieldPos(voff, U32_BYTES)?.let { bytes.i32(it) } ?: default

  fun i64(voff: Int, default: Long = 0L): Long =
    fieldPos(voff, I64_BYTES)?.let { bytes.i64(it) } ?: default

  fun nullableI64(voff: Int): Long? =
    fieldPos(voff, I64_BYTES)?.let { bytes.i64(it) }

  fun string(voff: Int, default: String = ""): String =
    fieldPos(voff, U32_BYTES)?.let { value.string(relativeTarget(it)) } ?: default

  fun stringVector(voff: Int): List<String> = vectorTargets(voff).map(value::string).toList()

  fun tableVector(voff: Int): Sequence<FlatBufferTable> = vectorTargets(voff).map { tableAt(value, it) }

  private fun vectorTargets(voff: Int): Sequence<Int> {
    val pos = fieldPos(voff, U32_BYTES) ?: return emptySequence()
    val vecPos = relativeTarget(pos)
    val count = bytes.u32(vecPos)
    val end = vecPos.toLong() + U32_BYTES + count * U32_BYTES.toLong()
    requireBounds(count <= Int.MAX_VALUE && end <= bytes.size, "FlatBuffer vector out of bounds")
    value.spend(end - vecPos)
    val start = vecPos + U32_BYTES
    return (0 until count.toInt()).asSequence().map { index -> relativeTarget(start + index * U32_BYTES) }
  }

  private fun fieldPos(voff: Int, size: Int): Int? {
    val validVoff = voff >= MIN_VTABLE_BYTES && voff + U16_BYTES <= vtableSize
    val fieldOffset = if (validVoff) bytes.u16(vtablePos + voff) else 0
    return if (fieldOffset == 0) {
      null
    } else {
      val pos = tablePos + fieldOffset
      requireBounds(pos >= 0 && pos + size <= bytes.size, "FlatBuffer field out of bounds")
      pos
    }
  }

  private fun relativeTarget(offsetPos: Int): Int {
    val target = offsetPos.toLong() + bytes.u32(offsetPos)
    requireBounds(target >= 0 && target + U32_BYTES <= bytes.size, "FlatBuffer offset out of bounds")
    return target.toInt()
  }

  companion object {
    fun root(bytes: ByteArray): FlatBufferTable {
      requireBounds(bytes.size >= U32_BYTES, "FlatBuffer shorter than root offset")
      val rootOffset = bytes.u32(0)
      requireBounds(rootOffset + U32_BYTES <= bytes.size, "FlatBuffer root offset out of bounds")
      return tableAt(StoredValue(bytes), rootOffset.toInt())
    }

    private fun tableAt(value: StoredValue, tablePos: Int): FlatBufferTable {
      val bytes = value.bytes
      requireBounds(tablePos >= 0 && tablePos + U32_BYTES <= bytes.size, "FlatBuffer table out of bounds")
      val vtablePos = tablePos.toLong() - bytes.i32(tablePos).toLong()
      requireBounds(vtablePos >= 0 && vtablePos + MIN_VTABLE_BYTES <= bytes.size, "FlatBuffer vtable out of bounds")
      val vtableSize = bytes.u16(vtablePos.toInt())
      requireBounds(vtableSize >= MIN_VTABLE_BYTES && vtablePos + vtableSize <= bytes.size, "FlatBuffer vtable size")
      return FlatBufferTable(value, tablePos, vtablePos.toInt(), vtableSize)
    }
  }
}

private class StoredValue(val bytes: ByteArray) {
  private var decodableBytes = bytes.size * DECODES_PER_STORED_BYTE + SPARE_DECODED_BYTES

  fun string(strPos: Int): String {
    val length = bytes.u32(strPos)
    val start = strPos.toLong() + U32_BYTES
    val end = start + length
    requireBounds(length <= Int.MAX_VALUE && end <= bytes.size, "FlatBuffer string out of bounds")
    spend(end - strPos)
    return bytes.decodeToString(start.toInt(), end.toInt())
  }

  fun spend(byteCount: Long) {
    decodableBytes -= byteCount
    if (decodableBytes < 0) throw CorruptObjectBoxException("FlatBuffer repeats its own bytes too often")
  }
}

private fun requireBounds(condition: Boolean, message: String) {
  if (!condition) throw CorruptObjectBoxException(message)
}
