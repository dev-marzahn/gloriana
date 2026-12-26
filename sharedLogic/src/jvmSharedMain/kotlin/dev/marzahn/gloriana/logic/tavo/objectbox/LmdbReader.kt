package dev.marzahn.gloriana.logic.tavo.objectbox

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.tavo.CorruptObjectBoxException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap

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
private const val INVALID_PAGE = -1L
private const val MAX_TREE_DEPTH = 64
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
  private val pagesInOrder: MutableSet<Long> = ConcurrentHashMap.newKeySet()

  fun get(key: ByteArray): ByteArray? {
    if (rootPage == INVALID_PAGE) return null
    var pageNo = rootPage
    repeat(MAX_TREE_DEPTH) {
      when (val page = readPage(pageNo)) {
        is TreePage.Branch -> pageNo = page.childPage(page.childIndexFor(key))
        is TreePage.Leaf -> return page.valueOf(key)?.let(::read)
      }
    }
    throw treeTooDeep()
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
    private val pagesRead = ClaimedRanges()
    private val branches = ArrayDeque<OpenBranch>()
    private var lastKey: ByteArray? = null

    fun run() {
      visit(rootPage)
      while (branches.isNotEmpty()) {
        val branch = branches.last()
        val childIndex = branch.nextChild++
        if (childIndex == branch.page.count || startsPastEnd(branch.page, childIndex)) {
          branches.removeLast()
        } else {
          visit(branch.page.childPage(childIndex))
        }
      }
    }

    private fun visit(pageNo: Long) {
      checkCancelled()
      if (branches.size == MAX_TREE_DEPTH) throw treeTooDeep()
      claimPages(pageNo, count = 1L)
      when (val page = readPage(pageNo)) {
        is TreePage.Branch -> branches.addLast(OpenBranch(page, page.childIndexFor(startInclusive)))
        is TreePage.Leaf -> scanLeaf(page)
      }
    }

    private fun startsPastEnd(page: TreePage.Branch, childIndex: Int): Boolean =
      childIndex > 0 && isPastEnd(page.key(childIndex))

    private fun isPastEnd(key: ByteArray): Boolean = endExclusive != null && compareUnsigned(key, endExclusive) >= 0

    private fun scanLeaf(page: TreePage.Leaf) {
      val nodesRead = ClaimedRanges()
      for (index in 0 until page.count) {
        checkCancelled()
        val key = page.key(index)
        if (compareUnsigned(key, startInclusive) < 0) continue
        if (isPastEnd(key)) return
        requireAfterLastKey(key)
        onEntry(key, readOnce(page.value(index), nodesRead))
      }
    }

    private fun requireAfterLastKey(key: ByteArray) {
      val previous = lastKey
      if (previous != null && compareUnsigned(key, previous) <= 0) {
        throw CorruptObjectBoxException("Keys out of order")
      }
      lastKey = key
    }

    private fun readOnce(value: NodeValue, nodesRead: ClaimedRanges): ByteArray {
      if (!nodesRead.claim(value.nodeStart.toLong(), (value.nodeEnd - value.nodeStart).toLong())) {
        throw CorruptObjectBoxException("Node at ${value.nodeStart} overlaps another")
      }
      if (value is NodeValue.Overflow) claimPages(value.firstPage, value.pageCount(pageSize))
      return read(value)
    }

    private fun claimPages(first: Long, count: Long) {
      if (!pagesRead.claim(first, count)) throw CorruptObjectBoxException("Page $first is listed more than once")
    }
  }

  private fun read(value: NodeValue): ByteArray = when (value) {
    is NodeValue.Inline -> value.bytes
    is NodeValue.Overflow -> readOverflow(value)
  }

  private fun readPage(pageNo: Long): TreePage {
    val page = TreePage.of(readExact(channel, positionOf(pageNo), pageSize))
    if (pageNo !in pagesInOrder) {
      page.requireKeysInOrder()
      pagesInOrder += pageNo
    }
    return page
  }

  private fun readOverflow(value: NodeValue.Overflow): ByteArray {
    val start = positionOf(value.firstPage) + PAGE_HEADER_BYTES
    if (value.size > MAX_OVERFLOW_BYTES || start + value.size > fileSize) {
      throw CorruptObjectBoxException("Overflow payload exceeds file bounds")
    }
    return readExact(channel, start, value.size.toInt())
  }

  private fun positionOf(pageNo: Long): Long {
    if (pageNo !in 0 until fileSize / pageSize) throw CorruptObjectBoxException("Page $pageNo out of bounds")
    return pageNo * pageSize
  }

  private class OpenBranch(val page: TreePage.Branch, var nextChild: Int)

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

private fun treeTooDeep() = CorruptObjectBoxException("B+tree depth exceeded")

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
