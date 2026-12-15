package dev.marzahn.gloriana.logic.files

import dev.marzahn.gloriana.logic.assets.storeIo
import dev.marzahn.gloriana.logic.characters.files.CardLimits
import dev.marzahn.gloriana.logic.characters.files.DamagedFile
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

private const val END_OF_DIRECTORY_SIGNATURE = 0x06054b50
private const val ZIP64_LOCATOR_SIGNATURE = 0x07064b50
private const val ZIP64_END_SIGNATURE = 0x06064b50
private const val CENTRAL_ENTRY_SIGNATURE = 0x02014b50
private const val LOCAL_HEADER_SIGNATURE = 0x04034b50
private const val ZIP64_EXTRA_HEADER_ID = 0x0001
private const val END_OF_DIRECTORY_LENGTH = 22
private const val ZIP64_LOCATOR_LENGTH = 20
private const val ZIP64_END_MIN_LENGTH = 56
private const val MAX_COMMENT_LENGTH = 0xFFFF
private const val CENTRAL_ENTRY_LENGTH = 46
private const val CENTRAL_FLAGS_AT = 8
private const val CENTRAL_METHOD_AT = 10
private const val CENTRAL_CRC_AT = 16
private const val CENTRAL_COMPRESSED_SIZE_AT = 20
private const val CENTRAL_SIZE_AT = 24
private const val CENTRAL_NAME_LENGTH_AT = 28
private const val CENTRAL_EXTRA_LENGTH_AT = 30
private const val CENTRAL_COMMENT_LENGTH_AT = 32
private const val CENTRAL_LOCAL_HEADER_AT = 42
private const val END_ENTRY_COUNT_AT = 10
private const val END_DIRECTORY_SIZE_AT = 12
private const val END_DIRECTORY_OFFSET_AT = 16
private const val ZIP64_LOCATOR_END_OFFSET_AT = 8
private const val ZIP64_END_ENTRY_COUNT_AT = 32
private const val ZIP64_END_DIRECTORY_SIZE_AT = 40
private const val ZIP64_END_DIRECTORY_OFFSET_AT = 48
private const val LOCAL_HEADER_LENGTH = 30
private const val LOCAL_FLAGS_AT = 6
private const val LOCAL_NAME_LENGTH_AT = 26
private const val LOCAL_EXTRA_LENGTH_AT = 28
private const val FLAG_ENCRYPTED = 0x0001
private const val FLAG_UTF8_NAME = 0x0800
private const val STORED = 0
private const val DEFLATED = 8
private const val UNSIGNED_SHORT = 0xFFFF
private const val UNSIGNED_INT = 0xFFFFFFFFL
private const val EXTRA_HEADER_SIZE = 4
private const val LONG_BYTES = 8
private const val MAX_DIRECTORY_BYTES = 64 * 1024 * 1024L
private const val ZIP_BOMB_MIN_BYTES = 1024L * 1024L
private const val ASCII_LIMIT = 0x80
private const val BYTE_MASK = 0xFF
private const val CP437_HIGH =
  "ÇüéâäàåçêëèïîìÄÅÉæÆôöòûùÿÖÜ¢£¥₧ƒáíóúñÑªº¿⌐¬½¼¡«»░▒▓│┤╡╢╖╕╣║╗╝╜╛┐" +
    "└┴┬├─┼╞╟╚╔╩╦╠═╬╧╨╤╥╙╘╒╓╫╪┘┌█▄▌▐▀αßΓπΣσµτΦΘΩδ∞φε∩≡±≥≤⌠⌡÷≈°∙·√ⁿ²■\u00A0"

internal class EntryLargerThanDeclared : RuntimeException("a zip entry unpacks past its declared size")

internal class ZipEntryInfo(
  val name: String,
  val method: Int,
  val flags: Int,
  val crc32: Long,
  val compressedSize: Long,
  val size: Long,
  val localHeaderOffset: Long,
) {
  val isDirectory: Boolean
    get() = name.endsWith("/")

  val isEncrypted: Boolean
    get() = flags and FLAG_ENCRYPTED != 0
}

internal object ZipPath {
  private val DRIVE = Regex("^[A-Za-z]:")

  fun of(name: String): String? {
    val slashed = name.replace('\\', '/')
    val absolute = slashed.startsWith("/") || DRIVE.containsMatchIn(slashed)
    return if (absolute) null else withinRoot(slashed.split('/'))
  }

  private fun withinRoot(segments: List<String>): String? {
    val kept = ArrayDeque<String>()
    var escapes = false
    for (segment in segments) {
      when (segment) {
        "", "." -> Unit
        ".." -> escapes = escapes || kept.removeLastOrNull() == null
        else -> kept.addLast(segment)
      }
    }
    return if (escapes) null else kept.joinToString("/")
  }
}

internal fun expandsTooMuch(size: Long, compressedSize: Long): Boolean = when {
  size <= ZIP_BOMB_MIN_BYTES || compressedSize < 0L -> false
  compressedSize == 0L -> true
  else -> size > compressedSize * CardLimits.ZIP_EXPANSION_RATIO
}

private data class CentralDirectoryLocation(
  val entryCount: Long,
  val directorySize: Long,
  val directoryOffset: Long,
)

internal class ZipArchive(private val source: SeekableByteSource) : AutoCloseable {
  val entries: List<ZipEntryInfo> = readCentralDirectory()

  companion object {
    fun open(file: Path): ZipArchive {
      val channel = storeIo { FileChannel.open(file, StandardOpenOption.READ) }
      var archive: ZipArchive? = null
      try {
        val byteSource = ChannelSeekableSource(channel, storeIo { channel.size() })
        archive = ZipArchive(byteSource)
        return archive
      } finally {
        if (archive == null) runCatching { channel.close() }
      }
    }
  }

  fun declaredContent(entry: ZipEntryInfo): InputStream {
    checkZip(!entry.isEncrypted) { "encrypted zip entry" }
    val header = bytesAt(entry.localHeaderOffset, LOCAL_HEADER_LENGTH.toLong())
    checkZip(header.getInt(0) == LOCAL_HEADER_SIGNATURE) { "a zip entry has no local header" }
    checkZip(header.uShort(LOCAL_FLAGS_AT) and FLAG_ENCRYPTED == 0) { "encrypted zip entry" }
    if (entry.method == STORED) {
      checkZip(entry.compressedSize == entry.size) { "stored zip entry size mismatch" }
    }
    val dataStart = entry.localHeaderOffset + LOCAL_HEADER_LENGTH +
      header.uShort(LOCAL_NAME_LENGTH_AT) + header.uShort(LOCAL_EXTRA_LENGTH_AT)
    checkZip(dataStart >= 0 && entry.compressedSize >= 0 && dataStart <= source.size - entry.compressedSize) {
      "a zip entry points past the archive"
    }
    val raw = SeekableSliceInputStream(source, dataStart, entry.compressedSize)
    val content = when (entry.method) {
      STORED -> DamageOnZipError(raw)
      DEFLATED -> DamageOnZipError(RawInflaterInputStream(raw))
      else -> throw DamagedFile("unsupported compression method ${entry.method}")
    }
    return VerifiedContentInputStream(content, entry.size, entry.crc32)
  }

  override fun close() = source.close()

  private fun readCentralDirectory(): List<ZipEntryInfo> {
    val location = locateCentralDirectory()
    checkZip(location.directorySize <= MAX_DIRECTORY_BYTES && location.entryCount <= Int.MAX_VALUE) {
      "central directory exceeds limits"
    }
    val directory = bytesAt(location.directoryOffset, location.directorySize)
    var position = 0
    val count = location.entryCount.toInt()
    return List(count) {
      checkZip(
        position + CENTRAL_ENTRY_LENGTH <= directory.limit() &&
          directory.getInt(position) == CENTRAL_ENTRY_SIGNATURE,
      ) { "broken central directory entry" }
      val nameLength = directory.uShort(position + CENTRAL_NAME_LENGTH_AT)
      val extraLength = directory.uShort(position + CENTRAL_EXTRA_LENGTH_AT)
      val commentLength = directory.uShort(position + CENTRAL_COMMENT_LENGTH_AT)
      val recordEnd = position + CENTRAL_ENTRY_LENGTH + nameLength + extraLength + commentLength
      checkZip(recordEnd <= directory.limit()) { "truncated central directory entry" }
      val flags = directory.uShort(position + CENTRAL_FLAGS_AT)
      val name = decodeEntryName(directory.array(), position + CENTRAL_ENTRY_LENGTH, nameLength, flags)
      val entry = parseEntry(
        directory = directory,
        position = position,
        name = name,
        flags = flags,
        extraStart = position + CENTRAL_ENTRY_LENGTH + nameLength,
        extraLength = extraLength,
      )
      position = recordEnd
      entry
    }
  }

  private fun parseEntry(
    directory: ByteBuffer,
    position: Int,
    name: String,
    flags: Int,
    extraStart: Int,
    extraLength: Int,
  ): ZipEntryInfo {
    var size = directory.uInt(position + CENTRAL_SIZE_AT)
    var compressedSize = directory.uInt(position + CENTRAL_COMPRESSED_SIZE_AT)
    var localHeaderOffset = directory.uInt(position + CENTRAL_LOCAL_HEADER_AT)
    if (size == UNSIGNED_INT || compressedSize == UNSIGNED_INT || localHeaderOffset == UNSIGNED_INT) {
      val zip64 = findZip64Extra(directory, extraStart, extraLength)
        ?: throw DamagedFile("missing zip64 extra field")
      var cursor = 0
      if (size == UNSIGNED_INT) {
        size = zip64.longAt(cursor)
        cursor += LONG_BYTES
      }
      if (compressedSize == UNSIGNED_INT) {
        compressedSize = zip64.longAt(cursor)
        cursor += LONG_BYTES
      }
      if (localHeaderOffset == UNSIGNED_INT) {
        localHeaderOffset = zip64.longAt(cursor)
      }
    }
    checkZip(size >= 0 && compressedSize >= 0 && localHeaderOffset >= 0) { "negative zip64 entry field" }
    return ZipEntryInfo(
      name = name,
      method = directory.uShort(position + CENTRAL_METHOD_AT),
      flags = flags,
      crc32 = directory.uInt(position + CENTRAL_CRC_AT),
      compressedSize = compressedSize,
      size = size,
      localHeaderOffset = localHeaderOffset,
    )
  }

  private fun findZip64Extra(directory: ByteBuffer, start: Int, length: Int): ByteBuffer? {
    var offset = start
    val end = start + length
    while (offset + EXTRA_HEADER_SIZE <= end) {
      val headerId = directory.uShort(offset)
      val fieldSize = directory.uShort(offset + 2)
      val dataStart = offset + EXTRA_HEADER_SIZE
      checkZip(dataStart + fieldSize <= end) { "truncated zip extra field" }
      if (headerId == ZIP64_EXTRA_HEADER_ID) {
        return ByteBuffer.wrap(directory.array(), dataStart, fieldSize).slice().order(ByteOrder.LITTLE_ENDIAN)
      }
      offset = dataStart + fieldSize
    }
    return null
  }

  private fun locateCentralDirectory(): CentralDirectoryLocation {
    val fileLength = source.size
    val tailLength = minOf(fileLength, (END_OF_DIRECTORY_LENGTH + MAX_COMMENT_LENGTH).toLong()).toInt()
    checkZip(tailLength >= END_OF_DIRECTORY_LENGTH) { "too short for a zip" }
    val tailOffset = fileLength - tailLength
    val tail = bytesAt(tailOffset, tailLength.toLong())
    val eocdInTail = (tailLength - END_OF_DIRECTORY_LENGTH downTo 0)
      .firstOrNull { tail.getInt(it) == END_OF_DIRECTORY_SIGNATURE }
      ?: throw DamagedFile("no zip end of central directory")
    val eocdOffset = tailOffset + eocdInTail
    val eocd = ByteBuffer.wrap(tail.array(), eocdInTail, END_OF_DIRECTORY_LENGTH).slice().order(ByteOrder.LITTLE_ENDIAN)
    val count = eocd.uShort(END_ENTRY_COUNT_AT).toLong()
    val size = eocd.uInt(END_DIRECTORY_SIZE_AT)
    val offset = eocd.uInt(END_DIRECTORY_OFFSET_AT)
    val needsZip64 = count == UNSIGNED_SHORT.toLong() || size == UNSIGNED_INT || offset == UNSIGNED_INT
    return if (needsZip64 || hasZip64Locator(eocdOffset)) {
      readZip64EndOfDirectory(eocdOffset)
    } else {
      CentralDirectoryLocation(entryCount = count, directorySize = size, directoryOffset = offset)
    }
  }

  private fun hasZip64Locator(eocdOffset: Long): Boolean {
    if (eocdOffset < ZIP64_LOCATOR_LENGTH) return false
    val locator = bytesAt(eocdOffset - ZIP64_LOCATOR_LENGTH, ZIP64_LOCATOR_LENGTH.toLong())
    return locator.getInt(0) == ZIP64_LOCATOR_SIGNATURE
  }

  private fun readZip64EndOfDirectory(eocdOffset: Long): CentralDirectoryLocation {
    checkZip(eocdOffset >= ZIP64_LOCATOR_LENGTH) { "missing zip64 locator" }
    val locator = bytesAt(eocdOffset - ZIP64_LOCATOR_LENGTH, ZIP64_LOCATOR_LENGTH.toLong())
    checkZip(locator.getInt(0) == ZIP64_LOCATOR_SIGNATURE) { "broken zip64 locator" }
    val zip64EndOffset = locator.getLong(ZIP64_LOCATOR_END_OFFSET_AT)
    val zip64End = bytesAt(zip64EndOffset, ZIP64_END_MIN_LENGTH.toLong())
    checkZip(zip64End.getInt(0) == ZIP64_END_SIGNATURE) { "broken zip64 end of directory" }
    val count = zip64End.getLong(ZIP64_END_ENTRY_COUNT_AT)
    val size = zip64End.getLong(ZIP64_END_DIRECTORY_SIZE_AT)
    val offset = zip64End.getLong(ZIP64_END_DIRECTORY_OFFSET_AT)
    checkZip(count >= 0 && size >= 0 && offset >= 0) { "negative zip64 directory field" }
    return CentralDirectoryLocation(entryCount = count, directorySize = size, directoryOffset = offset)
  }

  private fun bytesAt(offset: Long, length: Long): ByteBuffer {
    val outside = offset < 0 || length < 0 || length > Int.MAX_VALUE || offset + length > source.size
    checkZip(!outside) { "zip offset outside archive" }
    val bytes = ByteArray(length.toInt())
    var readTotal = 0
    while (readTotal < bytes.size) {
      val count = source.readAt(offset + readTotal, bytes, readTotal, bytes.size - readTotal)
      checkZip(count > 0) { "unexpected end of archive" }
      readTotal += count
    }
    return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
  }
}

private class ChannelSeekableSource(
  private val channel: FileChannel,
  override val size: Long,
) : SeekableByteSource {
  override fun readAt(position: Long, into: ByteArray, offset: Int, length: Int): Int =
    storeIo { channel.read(ByteBuffer.wrap(into, offset, length), position) }

  override fun close() = channel.close()
}

private inline fun checkZip(condition: Boolean, message: () -> String) {
  if (!condition) throw DamagedFile(message())
}

private fun ByteBuffer.uShort(at: Int) = getShort(at).toInt() and UNSIGNED_SHORT

private fun ByteBuffer.uInt(at: Int) = getInt(at).toLong() and UNSIGNED_INT

private fun ByteBuffer.longAt(at: Int): Long {
  checkZip(at + LONG_BYTES <= limit()) { "truncated zip64 extra field" }
  return getLong(at)
}

private class SeekableSliceInputStream(
  private val source: SeekableByteSource,
  private val start: Long,
  private val length: Long,
) : InputStream() {
  private var offset = 0L
  private val single = ByteArray(1)

  override fun read(): Int = if (read(single, 0, 1) == -1) -1 else single[0].toUByte().toInt()

  override fun read(b: ByteArray, off: Int, len: Int): Int {
    if (offset >= length) return -1
    val toRead = minOf(len.toLong(), length - offset).toInt()
    val read = source.readAt(start + offset, b, off, toRead)
    if (read > 0) offset += read
    return read
  }

  override fun close() = Unit
}

private class RawInflaterInputStream(
  raw: InputStream,
  private val inflater: Inflater = Inflater(true),
) : InflaterInputStream(SequenceInputStream(raw, ByteArrayInputStream(ByteArray(1))), inflater) {
  override fun close() {
    super.close()
    inflater.end()
  }
}

private class DamageOnZipError(input: InputStream) : FilterInputStream(input) {
  override fun read(): Int = guarded { super.read() }

  override fun read(b: ByteArray, off: Int, len: Int): Int = guarded { super.read(b, off, len) }

  private fun guarded(read: () -> Int): Int = try {
    read()
  } catch (error: IOException) {
    throw DamagedFile("a zip entry can't be read", error)
  }
}

private fun decodeEntryName(bytes: ByteArray, offset: Int, length: Int, flags: Int): String =
  if (flags and FLAG_UTF8_NAME != 0) {
    String(bytes, offset, length, Charsets.UTF_8)
  } else {
    CharArray(length) { index ->
      val unsigned = bytes[offset + index].toInt() and BYTE_MASK
      if (unsigned < ASCII_LIMIT) unsigned.toChar() else CP437_HIGH[unsigned - ASCII_LIMIT]
    }.concatToString()
  }

private class VerifiedContentInputStream(
  private val content: InputStream,
  private val expectedSize: Long,
  private val expectedCrc: Long,
) : InputStream() {
  private val crc = CRC32()
  private val single = ByteArray(1)
  private var bytesRead = 0L
  private var verified = false
  private var overflowed = false

  override fun read(): Int = if (read(single, 0, 1) == -1) -1 else single[0].toUByte().toInt()

  override fun read(b: ByteArray, off: Int, len: Int): Int {
    val remaining = expectedSize - bytesRead
    return when {
      len == 0 -> 0
      remaining == 0L -> {
        verifyAtEnd()
        -1
      }
      else -> {
        val count = content.read(b, off, minOf(len.toLong(), remaining).toInt())
        if (count == -1) {
          verifyAtEnd()
        } else {
          crc.update(b, off, count)
          bytesRead += count
          if (bytesRead == expectedSize) verifyAtEnd()
        }
        count
      }
    }
  }

  override fun close() = content.close()

  private fun verifyAtEnd() {
    if (verified) return
    checkZip(bytesRead == expectedSize) { "zip entry shorter than declared" }
    if (overflowed || content.read() != -1) {
      overflowed = true
      throw EntryLargerThanDeclared()
    }
    checkZip(crc.value == expectedCrc) { "zip entry CRC mismatch" }
    verified = true
  }
}
