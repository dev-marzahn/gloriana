package dev.marzahn.gloriana.logic.tavo.objectbox

import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val BYTE_MASK = 0xFF
private const val SHIFT_8 = 8
private const val INT_BYTES = 4
private const val LONG_BYTES = 8
private const val UINT32_MASK = 0xFFFFFFFFL

internal fun compareUnsigned(a: ByteArray, b: ByteArray): Int {
  val common = minOf(a.size, b.size)
  for (index in 0 until common) {
    val diff = (a[index].toInt() and BYTE_MASK) - (b[index].toInt() and BYTE_MASK)
    if (diff != 0) return diff
  }
  return a.size.compareTo(b.size)
}

internal fun ByteArray.u16(offset: Int): Int =
  (this[offset].toInt() and BYTE_MASK) or ((this[offset + 1].toInt() and BYTE_MASK) shl SHIFT_8)

internal fun ByteArray.i32(offset: Int): Int =
  ByteBuffer.wrap(this, offset, INT_BYTES).order(ByteOrder.LITTLE_ENDIAN).int

internal fun ByteArray.u32(offset: Int): Long = i32(offset).toLong() and UINT32_MASK

internal fun ByteArray.i64(offset: Int): Long =
  ByteBuffer.wrap(this, offset, LONG_BYTES).order(ByteOrder.LITTLE_ENDIAN).long

internal fun ByteArray.beU32(offset: Int): Long =
  ByteBuffer.wrap(this, offset, INT_BYTES).order(ByteOrder.BIG_ENDIAN).int.toLong() and UINT32_MASK

internal fun ByteArray.beI64(offset: Int): Long =
  ByteBuffer.wrap(this, offset, LONG_BYTES).order(ByteOrder.BIG_ENDIAN).long

internal fun bigEndianU32(value: Long): ByteArray =
  ByteBuffer.allocate(INT_BYTES).order(ByteOrder.BIG_ENDIAN).putInt(value.toInt()).array()
