package dev.marzahn.gloriana.logic.tavo.objectbox

import dev.marzahn.gloriana.logic.tavo.CorruptObjectBoxException

internal const val PAGE_HEADER_BYTES = 16
private const val PAGE_FLAGS_OFFSET = 10
private const val PAGE_LOWER_OFFSET = 12
private const val NODE_HEADER_BYTES = 8
private const val NODE_HI_OFFSET = 2
private const val NODE_FLAGS_OFFSET = 4
private const val NODE_KSIZE_OFFSET = 6
private const val OVERFLOW_PTR_BYTES = 8
private const val FLAG_BRANCH = 0x01
private const val FLAG_LEAF = 0x02
private const val FLAG_BIGDATA = 0x01
private const val SHIFT_16 = 16
private const val SHIFT_32 = 32

internal sealed class TreePage(protected val bytes: ByteArray, private val firstKeyIndex: Int) {
  val count: Int = nodeCount(bytes)

  fun requireKeysInOrder() {
    for (index in firstKeyIndex + 1 until count) {
      if (compareUnsigned(key(index - 1), key(index)) >= 0) throw CorruptObjectBoxException("Keys out of order")
    }
  }

  fun key(index: Int): ByteArray {
    val offset = nodeOffset(index)
    val start = offset + NODE_HEADER_BYTES
    val end = start + bytes.u16(offset + NODE_KSIZE_OFFSET)
    if (end > bytes.size) throw CorruptObjectBoxException("Key exceeds page bounds")
    return bytes.copyOfRange(start, end)
  }

  protected fun lastIndexUpTo(key: ByteArray): Int? {
    var low = firstKeyIndex
    var high = count - 1
    while (low <= high) {
      val mid = (low + high) ushr 1
      if (compareUnsigned(key(mid), key) <= 0) low = mid + 1 else high = mid - 1
    }
    return high.takeIf { it >= firstKeyIndex }
  }

  protected fun nodeOffset(index: Int): Int {
    val offset = bytes.u16(PAGE_HEADER_BYTES + index * 2)
    if (offset < PAGE_HEADER_BYTES || offset + NODE_HEADER_BYTES > bytes.size) {
      throw CorruptObjectBoxException("Node offset out of bounds: $offset")
    }
    return offset
  }

  class Branch(bytes: ByteArray) : TreePage(bytes, firstKeyIndex = 1) {
    init {
      if (count == 0) throw CorruptObjectBoxException("Empty branch page")
    }

    fun childIndexFor(key: ByteArray): Int = lastIndexUpTo(key) ?: 0

    fun childPage(index: Int): Long {
      val offset = nodeOffset(index)
      val lo = bytes.u16(offset).toLong()
      val hi = bytes.u16(offset + NODE_HI_OFFSET).toLong()
      val flags = bytes.u16(offset + NODE_FLAGS_OFFSET).toLong()
      return lo or (hi shl SHIFT_16) or (flags shl SHIFT_32)
    }
  }

  class Leaf(bytes: ByteArray) : TreePage(bytes, firstKeyIndex = 0) {
    fun valueOf(key: ByteArray): NodeValue? =
      lastIndexUpTo(key)?.takeIf { key(it).contentEquals(key) }?.let(::value)

    fun value(index: Int): NodeValue {
      val offset = nodeOffset(index)
      val valueStart = offset + NODE_HEADER_BYTES + bytes.u16(offset + NODE_KSIZE_OFFSET)
      val size = bytes.u16(offset).toLong() or (bytes.u16(offset + NODE_HI_OFFSET).toLong() shl SHIFT_16)
      return if (bytes.u16(offset + NODE_FLAGS_OFFSET) and FLAG_BIGDATA != 0) {
        val end = valueStart + OVERFLOW_PTR_BYTES
        if (end > bytes.size) throw CorruptObjectBoxException("Overflow pointer exceeds page bounds")
        NodeValue.Overflow(offset, end, firstPage = bytes.i64(valueStart), size)
      } else {
        val end = valueStart + size
        if (end > bytes.size) throw CorruptObjectBoxException("Value exceeds page bounds")
        NodeValue.Inline(offset, end.toInt(), bytes.copyOfRange(valueStart, end.toInt()))
      }
    }
  }

  companion object {
    fun of(bytes: ByteArray): TreePage {
      val flags = bytes.u16(PAGE_FLAGS_OFFSET)
      return when {
        flags and FLAG_BRANCH != 0 -> Branch(bytes)
        flags and FLAG_LEAF != 0 -> Leaf(bytes)
        else -> throw CorruptObjectBoxException("Unexpected page flags $flags")
      }
    }
  }
}

internal sealed interface NodeValue {
  val nodeStart: Int
  val nodeEnd: Int

  class Inline(override val nodeStart: Int, override val nodeEnd: Int, val bytes: ByteArray) : NodeValue

  class Overflow(
    override val nodeStart: Int,
    override val nodeEnd: Int,
    val firstPage: Long,
    val size: Long,
  ) : NodeValue {
    fun pageCount(pageSize: Int): Long = (PAGE_HEADER_BYTES + size + pageSize - 1) / pageSize
  }
}

private fun nodeCount(page: ByteArray): Int {
  val lower = page.u16(PAGE_LOWER_OFFSET)
  if (lower < PAGE_HEADER_BYTES || lower > page.size || (lower - PAGE_HEADER_BYTES) % 2 != 0) {
    throw CorruptObjectBoxException("Invalid page lower $lower")
  }
  return (lower - PAGE_HEADER_BYTES) / 2
}
