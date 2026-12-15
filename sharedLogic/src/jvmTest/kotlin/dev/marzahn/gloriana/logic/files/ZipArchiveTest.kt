package dev.marzahn.gloriana.logic.files

import dev.marzahn.gloriana.logic.characters.CardFixtures.zip
import dev.marzahn.gloriana.logic.characters.files.DamagedFile
import java.util.zip.ZipEntry
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ZipArchiveTest {
  @Test
  fun readsStoredAndDeflatedEntriesWithValidCrc() {
    val payload = "hello stored world".toByteArray()
    val storedArchive = zip("a.txt" to payload, method = ZipEntry.STORED)
    val deflatedArchive = zip("a.txt" to payload, method = ZipEntry.DEFLATED)

    assertContentEquals(payload, readEntry(storedArchive, "a.txt"))
    assertContentEquals(payload, readEntry(deflatedArchive, "a.txt"))
  }

  @Test
  fun refusesTruncatedStoredEntryWhenCompressedSizeIsShorterThanDeclared() {
    val payload = "hello stored world".toByteArray()
    val archive = zip("a.txt" to payload, method = ZipEntry.STORED)
    val broken = ZipFixtures.declareSizes(
      archive,
      entryName = "a.txt",
      size = payload.size.toLong(),
      compressedSize = payload.size - 4L,
    )

    assertFailsWith<DamagedFile> { readEntry(broken, "a.txt") }
  }

  @Test
  fun refusesTruncatedStoredEntryWhenDataExtendsPastArchiveEnd() {
    val payload = "hello stored world".toByteArray()
    val archive = zip("a.txt" to payload, method = ZipEntry.STORED)
    val broken = ZipFixtures.declareSizes(
      archive,
      entryName = "a.txt",
      size = payload.size + 500L,
      compressedSize = payload.size + 500L,
    )

    assertFailsWith<DamagedFile> { readEntry(broken, "a.txt") }
  }

  @Test
  fun refusesEncryptedStoredEntry() {
    val archive = zip("a.txt" to "secret".toByteArray(), method = ZipEntry.STORED)
    val encrypted = ZipFixtures.setCentralEncrypted(archive, "a.txt")

    assertFailsWith<DamagedFile> { readEntry(encrypted, "a.txt") }
  }

  @Test
  fun refusesEntryEncryptedOnlyInLocalHeader() {
    val archive = zip("a.txt" to "secret".toByteArray(), method = ZipEntry.DEFLATED)
    val encrypted = ZipFixtures.setLocalEncrypted(archive)

    assertFailsWith<DamagedFile> { readEntry(encrypted, "a.txt") }
  }

  @Test
  fun refusesStoredEntryWithBadCrc() {
    val archive = zip("a.txt" to "hello stored".toByteArray(), method = ZipEntry.STORED)
    val corrupted = ZipFixtures.corruptCentralCrc(archive, "a.txt")

    assertFailsWith<DamagedFile> { readEntry(corrupted, "a.txt") }
  }

  @Test
  fun refusesDeflatedEntryWithBadCrc() {
    val archive = zip("a.txt" to "hello deflated".toByteArray(), method = ZipEntry.DEFLATED)
    val corrupted = ZipFixtures.corruptCentralCrc(archive, "a.txt")

    assertFailsWith<DamagedFile> { readEntry(corrupted, "a.txt") }
  }

  @Test
  fun verifiesCrcAndSizeWhenCallerStopsAtExactlyDeclaredSizeAndOnSubsequentRead() {
    val payload = "hello exact read".toByteArray()
    val badCrcArchive = ZipFixtures.corruptCentralCrc(zip("a.txt" to payload, method = ZipEntry.STORED), "a.txt")
    ZipArchive(MemorySeekableByteSource(badCrcArchive)).use { zip ->
      val entry = zip.entries.single()
      zip.declaredContent(entry).use { stream ->
        assertFailsWith<DamagedFile> { stream.readNBytes(payload.size) }
        assertFailsWith<DamagedFile> { stream.read() }
      }
    }

    val largerThanDeclared = ZipFixtures.declareSizes(
      zip("a.txt" to payload, method = ZipEntry.DEFLATED),
      entryName = "a.txt",
      size = payload.size - 2L,
    )
    ZipArchive(MemorySeekableByteSource(largerThanDeclared)).use { zip ->
      val entry = zip.entries.single()
      zip.declaredContent(entry).use { stream ->
        assertFailsWith<EntryLargerThanDeclared> { stream.readNBytes(payload.size - 2) }
        assertFailsWith<EntryLargerThanDeclared> { stream.read() }
      }
    }
  }

  @Test
  fun decodesCp437EntryNamesWhenUtf8FlagIsUnset() {
    val archive = zip("cafX.txt" to "x".toByteArray(), method = ZipEntry.STORED)
    val patched = ZipFixtures.patchCentralEntry(archive, "cafX.txt") { buffer, pos ->
      val flags = buffer.getShort(pos + ZipFixtures.CENTRAL_FLAGS_OFFSET).toInt() and ZipFixtures.FLAG_UTF8.inv()
      buffer.putShort(pos + ZipFixtures.CENTRAL_FLAGS_OFFSET, flags.toShort())
      buffer.put(pos + ZipFixtures.CENTRAL_HEADER_SIZE + 3, 0x82.toByte())
    }

    ZipArchive(MemorySeekableByteSource(patched)).use { zip ->
      assertEquals(listOf("café.txt"), zip.entries.map { it.name })
    }
  }

  @Test
  fun exposesRawTraversalEntryNameForZipPathToReject() {
    val archive = zip("../escape.txt" to "x".toByteArray(), method = ZipEntry.STORED)

    ZipArchive(MemorySeekableByteSource(archive)).use { zip ->
      assertEquals(listOf("../escape.txt"), zip.entries.map { it.name })
      assertEquals(null, ZipPath.of(zip.entries.single().name))
    }
  }

  private fun readEntry(archive: ByteArray, name: String): ByteArray =
    ZipArchive(MemorySeekableByteSource(archive)).use { zip ->
      val entry = zip.entries.first { it.name == name }
      zip.declaredContent(entry).use { it.readBytes() }
    }
}

private class MemorySeekableByteSource(private val bytes: ByteArray) : SeekableByteSource {
  override val size: Long = bytes.size.toLong()

  override fun readAt(position: Long, into: ByteArray, offset: Int, length: Int): Int {
    if (position >= bytes.size) return -1
    val count = minOf(length, bytes.size - position.toInt())
    bytes.copyInto(into, offset, position.toInt(), position.toInt() + count)
    return count
  }

  override fun close() = Unit
}
