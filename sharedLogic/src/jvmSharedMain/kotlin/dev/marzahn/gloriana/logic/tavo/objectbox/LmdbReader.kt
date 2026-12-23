package dev.marzahn.gloriana.logic.tavo.objectbox

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.tavo.CorruptObjectBoxException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption

private const val LMDB_MAGIC = 0xBEEFC0DE.toInt()
private const val LMDB_VERSION = 1
private const val MIN_PAGE_SIZE = 4096
private const val MAX_PAGE_SIZE = 65536
private const val META_HEADER_BYTES = 256
private const val META_MAGIC_OFFSET = 16
private const val META_VERSION_OFFSET = 20
private const val META_PAGE_SIZE_OFFSET = 40
private const val META_MAIN_ROOT_OFFSET = 128
private const val META_TXNID_OFFSET = 144
private const val PAGE_HEADER_BYTES = 16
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
private const val INVALID_PAGE = -1L
private const val MAX_TREE_DEPTH = 64
private const val SHIFT_16 = 16
private const val SHIFT_32 = 32
private const val MAX_OVERFLOW_BYTES = 64 * 1024 * 1024

internal sealed interface LmdbOpenResult {
  class Opened(val reader: LmdbReader) : LmdbOpenResult

  data class UnsupportedPageSize(val pageSize: Int) : LmdbOpenResult

  data object Unreadable : LmdbOpenResult
}

internal class LmdbReader private constructor(
  private val channel: FileChannel,
  val pageSize: Int,
  private val rootPage: Long,
  private val fileSize: Long,
) : AutoCloseable {
  fun get(key: ByteArray): ByteArray? {
    if (rootPage == INVALID_PAGE) return null
    var pageNo = rootPage
    var depth = 0
    while (true) {
      if (++depth > MAX_TREE_DEPTH) throw CorruptObjectBoxException("B+tree depth exceeded")
      val page = readPage(pageNo)
      val flags = page.u16(PAGE_FLAGS_OFFSET)
      when {
        flags and FLAG_BRANCH != 0 -> pageNo = branchChildFor(page, key)
        flags and FLAG_LEAF != 0 -> return leafValueFor(page, key)
        else -> throw CorruptObjectBoxException("Unexpected page flags $flags")
      }
    }
  }

  fun scanRange(
    startInclusive: ByteArray,
    endExclusive: ByteArray?,
    checkCancelled: () -> Unit,
    onEntry: (key: ByteArray, value: ByteArray) -> Unit,
  ) {
    if (rootPage == INVALID_PAGE) return
    RangeScan(startInclusive, endExclusive, checkCancelled, onEntry).run()
  }

  override fun close() = channel.close()

  private inner class RangeScan(
    private val startInclusive: ByteArray,
    private val endExclusive: ByteArray?,
    private val checkCancelled: () -> Unit,
    private val onEntry: (key: ByteArray, value: ByteArray) -> Unit,
  ) {
    private val visited = HashSet<Long>()
    private val stack = ArrayDeque<Frame>()

    fun run() {
      visited.add(rootPage)
      stack.addLast(Frame(rootPage, 0, started = false))
      while (stack.isNotEmpty()) {
        checkCancelled()
        if (stack.size > MAX_TREE_DEPTH) throw CorruptObjectBoxException("B+tree depth exceeded")
        if (step()) return
      }
    }

    private fun step(): Boolean {
      val frame = stack.last()
      val page = readPage(frame.pageNo)
      val flags = page.u16(PAGE_FLAGS_OFFSET)
      return when {
        flags and FLAG_BRANCH != 0 -> {
          advanceBranch(frame, page)
          false
        }
        flags and FLAG_LEAF != 0 -> {
          stack.removeLast()
          scanLeaf(page)
        }
        else -> throw CorruptObjectBoxException("Unexpected page flags $flags")
      }
    }

    private fun advanceBranch(frame: Frame, page: ByteArray) {
      val count = pageKeyCount(page, pageSize)
      if (!frame.started) {
        frame.started = true
        frame.index = firstBranchIndex(page, pageSize, count, startInclusive)
      }
      if (frame.index >= count) {
        stack.removeLast()
        return
      }
      val childIndex = frame.index++
      val pastEnd = childIndex > 0 && endExclusive != null &&
        compareUnsigned(branchKey(page, pageSize, childIndex), endExclusive) >= 0
      if (pastEnd) {
        stack.removeLast()
      } else {
        val childPage = branchChildPage(page, pageSize, childIndex)
        if (!visited.add(childPage)) throw CorruptObjectBoxException("Cyclic B+tree page $childPage")
        stack.addLast(Frame(childPage, 0, started = false))
      }
    }

    private fun scanLeaf(page: ByteArray): Boolean {
      val count = pageKeyCount(page, pageSize)
      for (index in 0 until count) {
        checkCancelled()
        val offset = pageNodeOffset(page, pageSize, index)
        val key = pageNodeKey(page, pageSize, offset)
        if (compareUnsigned(key, startInclusive) < 0) continue
        if (endExclusive != null && compareUnsigned(key, endExclusive) >= 0) return true
        onEntry(key, leafNodeValue(page, offset))
      }
      return false
    }
  }

  private fun branchChildFor(page: ByteArray, key: ByteArray): Long {
    val count = pageKeyCount(page, pageSize)
    if (count == 0) throw CorruptObjectBoxException("Empty branch page")
    val index = firstBranchIndex(page, pageSize, count, key)
    return branchChildPage(page, pageSize, index)
  }

  private fun leafValueFor(page: ByteArray, key: ByteArray): ByteArray? {
    val count = pageKeyCount(page, pageSize)
    var low = 0
    var high = count - 1
    while (low <= high) {
      val mid = (low + high) ushr 1
      val offset = pageNodeOffset(page, pageSize, mid)
      val cmp = compareUnsigned(pageNodeKey(page, pageSize, offset), key)
      when {
        cmp == 0 -> return leafNodeValue(page, offset)
        cmp < 0 -> low = mid + 1
        else -> high = mid - 1
      }
    }
    return null
  }

  private fun leafNodeValue(page: ByteArray, offset: Int): ByteArray {
    val lo = page.u16(offset).toLong()
    val hi = page.u16(offset + NODE_HI_OFFSET).toLong()
    val flags = page.u16(offset + NODE_FLAGS_OFFSET)
    val ksize = page.u16(offset + NODE_KSIZE_OFFSET)
    val dataSize = lo or (hi shl SHIFT_16)
    val valueStart = offset + NODE_HEADER_BYTES + ksize
    return if (flags and FLAG_BIGDATA != 0) {
      if (valueStart + OVERFLOW_PTR_BYTES > pageSize) {
        throw CorruptObjectBoxException("Overflow pointer exceeds page bounds")
      }
      readOverflow(page.i64(valueStart), dataSize)
    } else {
      val valueEnd = valueStart + dataSize
      if (dataSize > pageSize || valueEnd > pageSize) throw CorruptObjectBoxException("Value exceeds page bounds")
      page.copyOfRange(valueStart, valueEnd.toInt())
    }
  }

  private fun readPage(pageNo: Long): ByteArray {
    val position = pageNo * pageSize.toLong()
    if (pageNo < 0 || position < 0 || position + pageSize > fileSize) {
      throw CorruptObjectBoxException("Page $pageNo out of bounds")
    }
    return readExact(channel, position, pageSize)
  }

  private fun readOverflow(overflowPage: Long, size: Long): ByteArray {
    val start = overflowPage * pageSize.toLong() + PAGE_HEADER_BYTES
    val invalid = overflowPage < 0 || size < 0 || size > MAX_OVERFLOW_BYTES || start < 0 || start + size > fileSize
    if (invalid) throw CorruptObjectBoxException("Overflow payload exceeds file bounds")
    return readExact(channel, start, size.toInt())
  }

  private class Frame(val pageNo: Long, var index: Int, var started: Boolean)

  companion object {
    fun open(path: Path): LmdbOpenResult {
      val channel = try {
        FileChannel.open(path, StandardOpenOption.READ)
      } catch (_: IOException) {
        return LmdbOpenResult.Unreadable
      }
      return open(channel)
    }

    fun open(channel: FileChannel): LmdbOpenResult {
      var keepOpen = false
      return try {
        val opened = openChannel(channel)
        if (opened is LmdbOpenResult.Opened) keepOpen = true
        opened
      } catch (_: IOException) {
        LmdbOpenResult.Unreadable
      } catch (_: CorruptObjectBoxException) {
        LmdbOpenResult.Unreadable
      } finally {
        if (!keepOpen) fallingBackTo(Unit, channel::close)
      }
    }

    private fun openChannel(channel: FileChannel): LmdbOpenResult {
      val fileSize = channel.size()
      val meta0 = if (fileSize >= META_HEADER_BYTES) parseMeta(readExact(channel, 0L, META_HEADER_BYTES)) else null
      return when {
        meta0 == null -> LmdbOpenResult.Unreadable
        !isSupportedPageSize(meta0.pageSize) -> LmdbOpenResult.UnsupportedPageSize(meta0.pageSize)
        fileSize < meta0.pageSize.toLong() * 2 -> LmdbOpenResult.Unreadable
        else -> openWithMeta(channel, meta0, fileSize)
      }
    }

    private fun openWithMeta(channel: FileChannel, meta0: MetaPage, fileSize: Long): LmdbOpenResult {
      val pageSize = meta0.pageSize
      val meta1 = parseMeta(readExact(channel, pageSize.toLong(), META_HEADER_BYTES))
        ?.takeIf { it.pageSize == pageSize }
      val active = if (meta1 != null && meta1.txnid.toULong() > meta0.txnid.toULong()) meta1 else meta0
      val rootValid = active.rootPage == INVALID_PAGE ||
        (active.rootPage >= 0 && (active.rootPage + 1) * pageSize.toLong() <= fileSize)
      return if (rootValid) {
        LmdbOpenResult.Opened(LmdbReader(channel, pageSize, active.rootPage, fileSize))
      } else {
        LmdbOpenResult.Unreadable
      }
    }
  }
}

private class MetaPage(val pageSize: Int, val rootPage: Long, val txnid: Long)

private fun parseMeta(bytes: ByteArray): MetaPage? {
  val validHeader = bytes.i32(META_MAGIC_OFFSET) == LMDB_MAGIC && bytes.i32(META_VERSION_OFFSET) == LMDB_VERSION
  return if (validHeader) {
    MetaPage(
      pageSize = bytes.i32(META_PAGE_SIZE_OFFSET),
      rootPage = bytes.i64(META_MAIN_ROOT_OFFSET),
      txnid = bytes.i64(META_TXNID_OFFSET),
    )
  } else {
    null
  }
}

private fun isSupportedPageSize(pageSize: Int): Boolean =
  pageSize in MIN_PAGE_SIZE..MAX_PAGE_SIZE && (pageSize and (pageSize - 1)) == 0

private fun readExact(channel: FileChannel, position: Long, length: Int): ByteArray {
  val bytes = ByteArray(length)
  val buffer = ByteBuffer.wrap(bytes)
  var current = position
  while (buffer.hasRemaining()) {
    val read = try {
      channel.read(buffer, current)
    } catch (error: IOException) {
      throw CorruptObjectBoxException(error.message ?: "LMDB read failed", error)
    }
    if (read <= 0) throw CorruptObjectBoxException("Unexpected end of LMDB file")
    current += read
  }
  return bytes
}

private fun pageKeyCount(page: ByteArray, pageSize: Int): Int {
  val lower = page.u16(PAGE_LOWER_OFFSET)
  if (lower < PAGE_HEADER_BYTES || lower > pageSize || (lower - PAGE_HEADER_BYTES) % 2 != 0) {
    throw CorruptObjectBoxException("Invalid page lower $lower")
  }
  return (lower - PAGE_HEADER_BYTES) / 2
}

private fun pageNodeOffset(page: ByteArray, pageSize: Int, index: Int): Int {
  val offset = page.u16(PAGE_HEADER_BYTES + index * 2)
  if (offset < PAGE_HEADER_BYTES || offset + NODE_HEADER_BYTES > pageSize) {
    throw CorruptObjectBoxException("Node offset out of bounds: $offset")
  }
  return offset
}

private fun pageNodeKey(page: ByteArray, pageSize: Int, offset: Int): ByteArray {
  val ksize = page.u16(offset + NODE_KSIZE_OFFSET)
  val start = offset + NODE_HEADER_BYTES
  val end = start + ksize
  if (end > pageSize) throw CorruptObjectBoxException("Key exceeds page bounds")
  return page.copyOfRange(start, end)
}

private fun branchKey(page: ByteArray, pageSize: Int, index: Int): ByteArray =
  pageNodeKey(page, pageSize, pageNodeOffset(page, pageSize, index))

private fun branchChildPage(page: ByteArray, pageSize: Int, index: Int): Long {
  val offset = pageNodeOffset(page, pageSize, index)
  val lo = page.u16(offset).toLong()
  val hi = page.u16(offset + NODE_HI_OFFSET).toLong()
  val flags = page.u16(offset + NODE_FLAGS_OFFSET).toLong()
  return lo or (hi shl SHIFT_16) or (flags shl SHIFT_32)
}

private fun firstBranchIndex(page: ByteArray, pageSize: Int, count: Int, key: ByteArray): Int {
  var low = 1
  var high = count - 1
  var candidate = 0
  while (low <= high) {
    val mid = (low + high) ushr 1
    val cmp = compareUnsigned(branchKey(page, pageSize, mid), key)
    if (cmp <= 0) {
      candidate = mid
      low = mid + 1
    } else {
      high = mid - 1
    }
  }
  return candidate
}
