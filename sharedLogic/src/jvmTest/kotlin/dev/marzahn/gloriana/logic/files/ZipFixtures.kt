package dev.marzahn.gloriana.logic.files

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object ZipFixtures {
  const val CENTRAL_HEADER_SIGNATURE = 0x02014b50
  const val LOCAL_HEADER_SIGNATURE = 0x04034b50
  const val CENTRAL_FLAGS_OFFSET = 8
  const val CENTRAL_CRC_OFFSET = 16
  const val CENTRAL_COMPRESSED_SIZE_OFFSET = 20
  const val CENTRAL_SIZE_OFFSET = 24
  const val CENTRAL_NAME_LENGTH_OFFSET = 28
  const val CENTRAL_HEADER_SIZE = 46
  const val LOCAL_FLAGS_OFFSET = 6
  const val LOCAL_SIZE_OFFSET = 22
  const val FLAG_ENCRYPTED = 0x0001
  const val FLAG_UTF8 = 0x0800
  private const val END_OF_DIRECTORY_SIGNATURE = 0x06054b50
  private const val END_OF_DIRECTORY_SIZE = 22
  private const val END_DIRECTORY_SIZE_OFFSET = 12
  private const val END_DIRECTORY_START_OFFSET = 16
  private const val ZIP64_END_SIGNATURE = 0x06064b50
  private const val ZIP64_END_SIZE = 56
  private const val ZIP64_END_LEADING_BYTES = 12L
  private const val ZIP64_LOCATOR_SIGNATURE = 0x07064b50
  private const val ZIP64_LOCATOR_SIZE = 20
  private const val ZIP64_VERSION: Short = 45
  private const val UNSIGNED_SHORT_MASK = 0xFFFF
  private const val MAX_UNSIGNED_INT = 0xFFFF_FFFFL

  fun findCentralHeader(archive: ByteArray, entryName: String): Int {
    val buffer = ByteBuffer.wrap(archive).order(ByteOrder.LITTLE_ENDIAN)
    var position = 0
    while (position <= archive.size - CENTRAL_HEADER_SIZE) {
      if (buffer.getInt(position) == CENTRAL_HEADER_SIGNATURE) {
        val nameLength = buffer.getShort(position + CENTRAL_NAME_LENGTH_OFFSET).toInt() and UNSIGNED_SHORT_MASK
        val nameEnd = position + CENTRAL_HEADER_SIZE + nameLength
        if (nameEnd <= archive.size) {
          val name = String(archive, position + CENTRAL_HEADER_SIZE, nameLength, Charsets.UTF_8)
          if (name == entryName) return position
        }
      }
      position++
    }
    error("entry $entryName not found")
  }

  fun patchCentralEntry(
    archive: ByteArray,
    entryName: String,
    patch: (ByteBuffer, Int) -> Unit,
  ): ByteArray {
    val copy = archive.copyOf()
    val buffer = ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN)
    val position = findCentralHeader(copy, entryName)
    patch(buffer, position)
    return copy
  }

  fun centralCompressedSize(archive: ByteArray, entryName: String): Int {
    val buffer = ByteBuffer.wrap(archive).order(ByteOrder.LITTLE_ENDIAN)
    val position = findCentralHeader(archive, entryName)
    return buffer.getInt(position + CENTRAL_COMPRESSED_SIZE_OFFSET)
  }

  fun declareSizes(
    archive: ByteArray,
    entryName: String,
    size: Long,
    compressedSize: Long? = null,
  ): ByteArray = patchCentralEntry(archive, entryName) { buffer, position ->
    require(size in 0L..MAX_UNSIGNED_INT) { "size $size out of unsigned 32-bit range" }
    if (compressedSize != null) {
      require(compressedSize in 0L..MAX_UNSIGNED_INT) {
        "compressedSize $compressedSize out of unsigned 32-bit range"
      }
      buffer.putInt(position + CENTRAL_COMPRESSED_SIZE_OFFSET, compressedSize.toUInt().toInt())
    }
    buffer.putInt(position + CENTRAL_SIZE_OFFSET, size.toUInt().toInt())
  }

  fun withUnderstatedEntry(
    honest: List<Pair<String, ByteArray>>,
    understated: Pair<String, ByteArray>,
    declaredSize: Long,
  ): ByteArray {
    val (name, content) = understated
    val deflated = ByteArrayOutputStream().also { out ->
      DeflaterOutputStream(out, Deflater(Deflater.DEFAULT_COMPRESSION, true)).use { it.write(content) }
    }.toByteArray()
    val archive = ByteArrayOutputStream().also { out ->
      ZipOutputStream(out).use { zip ->
        val entry = ZipEntry(name).apply {
          size = content.size.toLong()
          compressedSize = deflated.size.toLong()
          crc = CRC32().apply { update(content) }.value
        }
        zip.putNextEntry(entry)
        zip.write(content)
        for ((honestName, honestContent) in honest) {
          zip.putNextEntry(ZipEntry(honestName))
          zip.write(honestContent)
        }
      }
    }.toByteArray()
    ByteBuffer.wrap(archive).order(ByteOrder.LITTLE_ENDIAN).putInt(LOCAL_SIZE_OFFSET, declaredSize.toInt())
    return declareSizes(archive, name, declaredSize)
  }

  fun claimEntryCount(archive: ByteArray, entryCount: Long): ByteArray {
    val endOfDirectoryAt = archive.size - END_OF_DIRECTORY_SIZE
    val endOfDirectory = ByteBuffer.wrap(archive, endOfDirectoryAt, END_OF_DIRECTORY_SIZE).slice()
      .order(ByteOrder.LITTLE_ENDIAN)
    require(endOfDirectory.getInt(0) == END_OF_DIRECTORY_SIGNATURE) { "expected an archive without a comment" }
    val zip64Records = ByteBuffer.allocate(ZIP64_END_SIZE + ZIP64_LOCATOR_SIZE).order(ByteOrder.LITTLE_ENDIAN)
      .putInt(ZIP64_END_SIGNATURE)
      .putLong(ZIP64_END_SIZE - ZIP64_END_LEADING_BYTES)
      .putShort(ZIP64_VERSION)
      .putShort(ZIP64_VERSION)
      .putInt(0)
      .putInt(0)
      .putLong(entryCount)
      .putLong(entryCount)
      .putLong(endOfDirectory.getInt(END_DIRECTORY_SIZE_OFFSET).toLong())
      .putLong(endOfDirectory.getInt(END_DIRECTORY_START_OFFSET).toLong())
      .putInt(ZIP64_LOCATOR_SIGNATURE)
      .putInt(0)
      .putLong(endOfDirectoryAt.toLong())
      .putInt(1)
      .array()
    return archive.copyOf(endOfDirectoryAt) + zip64Records + archive.copyOfRange(endOfDirectoryAt, archive.size)
  }

  fun setCentralEncrypted(archive: ByteArray, entryName: String): ByteArray =
    patchCentralEntry(archive, entryName) { buffer, position ->
      val flags = buffer.getShort(position + CENTRAL_FLAGS_OFFSET).toInt() or FLAG_ENCRYPTED
      buffer.putShort(position + CENTRAL_FLAGS_OFFSET, flags.toShort())
    }

  fun setLocalEncrypted(archive: ByteArray): ByteArray {
    val copy = archive.copyOf()
    val buffer = ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN)
    require(buffer.getInt(0) == LOCAL_HEADER_SIGNATURE) { "expected local header at offset 0" }
    val flags = buffer.getShort(LOCAL_FLAGS_OFFSET).toInt() or FLAG_ENCRYPTED
    buffer.putShort(LOCAL_FLAGS_OFFSET, flags.toShort())
    return copy
  }

  fun corruptCentralCrc(archive: ByteArray, entryName: String): ByteArray =
    patchCentralEntry(archive, entryName) { buffer, position ->
      buffer.putInt(position + CENTRAL_CRC_OFFSET, buffer.getInt(position + CENTRAL_CRC_OFFSET) xor 1)
    }
}
