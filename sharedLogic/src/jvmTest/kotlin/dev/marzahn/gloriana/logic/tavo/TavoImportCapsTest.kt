package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.assets.CacheDirectory
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.files.ByteSource
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.files.FailingToReadFile
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.OpenedSeekableFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.SeekableByteSource
import dev.marzahn.gloriana.logic.files.SeekablePickedFile
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.listDirectoryEntries
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val SMALL_DATABASE_CAP = 64L * 1024L
private const val SMALL_ENTRY_CAP = 32L * 1024L
private const val SMALL_ARCHIVE_CAP = 256L * 1024L

class TavoImportCapsTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var harness: TavoTestHarness

  @BeforeEach
  fun open() {
    harness = TavoTestHarness(directory)
  }

  @AfterEach
  fun close() = harness.close()

  @Test
  fun nonSeekableDataMdbDeflateBombFailsAsUnsafeWithoutExceedingCap() {
    val opener = JvmTavoBackupOpener(smallLimits)
    val bomb = buildDeflateBombZip(OBJECTBOX_DATA_ENTRY, SMALL_DATABASE_CAP * 2)

    assertEquals(
      TavoBackupOpenResult.Failed(TavoBackupProblem.Unsafe),
      opener.open(CorpusFile("data-bomb.tbk", bomb)),
    )
    assertNoExtractLeftovers()
  }

  @Test
  fun seekableDataMdbDeflateBombFailsAsUnsafeWithoutExceedingCap() {
    val opener = JvmTavoBackupOpener(smallLimits)
    val file = writeBackup("data-bomb.tbk", buildDeflateBombZip(OBJECTBOX_DATA_ENTRY, SMALL_DATABASE_CAP * 2))

    assertEquals(
      TavoBackupOpenResult.Failed(TavoBackupProblem.Unsafe),
      opener.open(file),
    )
    assertNoExtractLeftovers()
  }

  @Test
  fun nonSeekableEntryDeflateBombFailsAsUnsafe() {
    val opener = JvmTavoBackupOpener(smallLimits)
    val bomb = buildDeflateBombZip("themes/bomb.bin", SMALL_ENTRY_CAP * 2)

    assertEquals(
      TavoBackupOpenResult.Failed(TavoBackupProblem.Unsafe),
      opener.open(CorpusFile("entry-bomb.tbk", bomb)),
    )
    assertNoExtractLeftovers()
  }

  @Test
  fun seekableEntryDeflateBombFailsAsUnsafe() {
    val opener = JvmTavoBackupOpener(smallLimits)
    val file = writeBackup("entry-bomb.tbk", buildDeflateBombZip("themes/bomb.bin", SMALL_ENTRY_CAP * 2))

    assertEquals(
      TavoBackupOpenResult.Failed(TavoBackupProblem.Unsafe),
      opener.open(file),
    )
    assertNoExtractLeftovers()
  }

  @Test
  fun archiveWithMoreThanTenThousandSmallEntriesOpensOnBothSeekableAndNonSeekablePaths() {
    val entries = buildList {
      add("backup_info.txt" to backupInfo())
      repeat(10_001) { index -> add("notes/$index.txt" to ByteArray(0)) }
    }
    val tbkBytes = buildZip(*entries.toTypedArray())
    val opener = JvmTavoBackupOpener()

    val sequential = assertIs<TavoBackupOpenResult.Opened>(opener.open(CorpusFile("many-entries.tbk", tbkBytes)))
    sequential.archive.close()

    val seekable = assertIs<TavoBackupOpenResult.Opened>(opener.open(writeBackup("many-entries.tbk", tbkBytes)))
    seekable.archive.close()
  }

  @Test
  fun totalArchiveCapBoundsSequentialScanWithoutRejectingSeekableArchive() {
    val limits = TavoArchiveLimits(
      maxEntryBytes = 4096L,
      maxDatabaseBytes = 4096L,
      maxArchiveBytes = 6000L,
    )
    val opener = JvmTavoBackupOpener(limits)
    val tbkBytes = buildZip(
      "backup_info.txt" to backupInfo(),
      "themes/a.bin" to ByteArray(3500) { 1 },
      "themes/b.bin" to ByteArray(3500) { 2 },
    )

    assertEquals(
      TavoBackupOpenResult.Failed(TavoBackupProblem.Unsafe),
      opener.open(CorpusFile("total-cap.tbk", tbkBytes)),
    )
    val seekable = assertIs<TavoBackupOpenResult.Opened>(opener.open(writeBackup("total-cap.tbk", tbkBytes)))
    seekable.archive.close()
  }

  @Test
  fun unknownSizeEntrySizesFreeSpaceCheckByArchiveCap() {
    val cap = 128L * 1024L
    val expectedNeeded = requiredBytes(cap)
    val unknownSizeEntry = TavoArchiveEntry(
      index = 0,
      path = OBJECTBOX_DATA_ENTRY,
      characterCardName = null,
      size = -1L,
      isDirectory = false,
      unsafe = false,
      duplicate = false,
    )
    var openCount = 0
    val archive = streamingArchive(unknownSizeEntry, maxDatabaseBytes = cap) {
      openCount++
      byteArraySource(ByteArray(0))
    }

    val lowSpaceOpener = JvmTavoDatabaseOpener(harness.extracts) { UsableSpace.Known(expectedNeeded - 1) }
    assertEquals(
      TavoDatabaseOpenResult.Failed(TavoBackupProblem.NotEnoughStorage(expectedNeeded)),
      lowSpaceOpener.open(archive),
    )
    assertEquals(0, openCount)
  }

  @Test
  fun freeSpaceIsReservedBeforeExtractionAndAllocationFailureStopsImport() {
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addPersona(TavoPersonaRow(1L, "Reserved", "desc", avatar = ""))
    }.build()
    val expectedNeeded = requiredBytes(dbBytes.size.toLong())
    val entry = TavoArchiveEntry(
      index = 0,
      path = OBJECTBOX_DATA_ENTRY,
      characterCardName = null,
      size = dbBytes.size.toLong(),
      isDirectory = false,
      unsafe = false,
      duplicate = false,
    )

    val events = mutableListOf<String>()
    val recordingCache = object : CacheDirectory {
      override fun path(): Path = harness.cacheDir

      override fun allocatableBytes(directory: Path): Long = expectedNeeded * 2

      override fun reclaimClearableCache(directory: Path, neededBytes: Long) {
        events += "allocate:$neededBytes:${directory.fileName}"
      }
    }
    val recordingOpener = JvmTavoDatabaseOpener(TavoExtractStore(recordingCache))
    val recordingArchive = streamingArchive(entry, maxDatabaseBytes = SMALL_DATABASE_CAP) {
      events += "openEntry"
      byteArraySource(dbBytes)
    }
    val opened = assertIs<TavoDatabaseOpenResult.Opened>(recordingOpener.open(recordingArchive))
    opened.database.close()
    assertEquals(listOf("allocate:$expectedNeeded:tavo-import", "openEntry"), events)

    var openedAfterFailedReserve = false
    val failingReserveCache = object : CacheDirectory {
      override fun path(): Path = harness.cacheDir

      override fun allocatableBytes(directory: Path): Long = expectedNeeded * 2

      override fun reclaimClearableCache(directory: Path, neededBytes: Long) {
        throw IOException("cache could not be cleared")
      }
    }
    val failingReserveOpener = JvmTavoDatabaseOpener(TavoExtractStore(failingReserveCache))
    val guardedArchive = streamingArchive(entry, maxDatabaseBytes = SMALL_DATABASE_CAP) {
      openedAfterFailedReserve = true
      byteArraySource(dbBytes)
    }
    RecordedFallbacks().use { fallbacks ->
      assertEquals(
        TavoDatabaseOpenResult.Failed(TavoBackupProblem.NotEnoughStorage(expectedNeeded)),
        failingReserveOpener.open(guardedArchive),
      )
      assertContains(fallbacks.entries.single(), "java.io.IOException")
    }
    assertEquals(false, openedAfterFailedReserve)
    assertNoExtractLeftovers()
  }

  @Test
  fun aBackupThatFailsWhileItsDatabaseIsReadLeavesOneEntry() {
    val entry = TavoArchiveEntry(
      index = 0,
      path = OBJECTBOX_DATA_ENTRY,
      characterCardName = null,
      size = 4096L,
      isDirectory = false,
      unsafe = false,
      duplicate = false,
    )
    val archive = streamingArchive(entry, maxDatabaseBytes = SMALL_DATABASE_CAP) {
      assertIs<OpenedFile.Opened>(FailingToReadFile("unplugged.tbk").open()).source
    }

    RecordedFallbacks().use { fallbacks ->
      assertEquals(
        TavoDatabaseOpenResult.Failed(TavoBackupProblem.CantBeOpened),
        JvmTavoDatabaseOpener(harness.extracts).open(archive),
      )
      assertContains(fallbacks.entries.single(), "java.io.IOException")
    }
    assertNoExtractLeftovers()
  }

  @Test
  fun aSeekableBackupWithAnUnreadableMiddleLeavesOneEntry() {
    val zip = buildZip("backup_info.txt" to backupInfo(), OBJECTBOX_DATA_ENTRY to incompressibleBytes())
    val file = UnreadableMiddleFile(writeBackup("bad-sector.tbk", zip))

    val entries = entriesLeftByFailedDatabase(TavoBackupProblem.Damaged, file)

    assertContains(entries.single(), "java.io.IOException")
  }

  @Test
  fun aDatabaseEntryWithAWrongChecksumIsDamagedAndLeavesNoEntry() {
    val zip = buildZip("backup_info.txt" to backupInfo(), OBJECTBOX_DATA_ENTRY to incompressibleBytes())
    val middle = zip.size / 2
    zip[middle] = (zip[middle].toInt() xor 1).toByte()

    val entries = entriesLeftByFailedDatabase(TavoBackupProblem.Damaged, writeBackup("wrong-checksum.tbk", zip))

    assertEquals(emptyList(), entries)
  }

  @Test
  fun aBackupCutShortAfterItsScanCantBeOpenedAndLeavesNoEntry() {
    val zip = buildZip("backup_info.txt" to backupInfo(), OBJECTBOX_DATA_ENTRY to incompressibleBytes())

    val entries = entriesLeftByFailedDatabase(
      TavoBackupProblem.CantBeOpened,
      fileChangingAfterFirstOpen(zip, zip.copyOf(zip.size / 2)),
    )

    assertEquals(emptyList(), entries)
  }

  private fun entriesLeftByFailedDatabase(problem: TavoBackupProblem, file: PickedFile): List<String> =
    RecordedFallbacks().use { fallbacks ->
      val opened = assertIs<TavoBackupOpenResult.Opened>(JvmTavoBackupOpener().open(file))
      opened.archive.use { archive ->
        assertEquals(
          TavoDatabaseOpenResult.Failed(problem),
          JvmTavoDatabaseOpener(harness.extracts).open(archive),
        )
      }
      assertNoExtractLeftovers()
      fallbacks.entries
    }

  @Test
  fun sequentialArchiveEnforcesCapIfStreamGrowsAfterScan() {
    val cap = 32L * 1024L
    val limits = TavoArchiveLimits(maxDatabaseBytes = cap, maxEntryBytes = cap, maxArchiveBytes = cap * 4)
    val smallZip = buildZip(
      "backup_info.txt" to backupInfo(),
      "objectbox/data.mdb" to ByteArray(4096) { 1 },
    )
    val grownZip = buildDeflateBombZip("objectbox/data.mdb", cap * 4)
    val shiftingFile = fileChangingAfterFirstOpen(smallZip, grownZip)

    val opened = assertIs<TavoBackupOpenResult.Opened>(JvmTavoBackupOpener(limits).open(shiftingFile))
    opened.archive.use { archive ->
      val dbOpener = JvmTavoDatabaseOpener(harness.extracts)
      assertEquals(TavoDatabaseOpenResult.Failed(TavoBackupProblem.Unsafe), dbOpener.open(archive))
    }
    assertNoExtractLeftovers()
  }

  @Test
  fun validObjectBoxBackupImportsFromSeekableAndNonSeekableFiles() = runTest {
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      addPersona(TavoPersonaRow(1L, "Traveler", "A wanderer", avatar = ""))
    }.build()
    val tbkBytes = buildZip(
      "backup_info.txt" to backupInfo(),
      "objectbox/data.mdb" to dbBytes,
    )

    val seekableOutcome = harness.importer().import(
      writeBackup("valid.tbk", tbkBytes),
      { error("unexpected duplicate") },
    )
    val seekableReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(seekableOutcome).report
    assertEquals(listOf("Traveler"), seekableReport.imported.map { it.name })

    val seqDir = Files.createTempDirectory(directory, "seq-valid")
    TavoTestHarness(seqDir).use { seqHarness ->
      val seqOutcome = seqHarness.importer().import(
        CorpusFile("valid.tbk", tbkBytes),
        { error("unexpected duplicate") },
      )
      val seqReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(seqOutcome).report
      assertEquals(listOf("Traveler"), seqReport.imported.map { it.name })
    }
  }

  private fun writeBackup(name: String, bytes: ByteArray): DesktopPickedFile {
    val path = directory.resolve(name)
    Files.write(path, bytes)
    return DesktopPickedFile(path)
  }

  private fun assertNoExtractLeftovers() {
    if (!Files.isDirectory(harness.extracts.directory)) return
    assertEquals(emptyList(), harness.extracts.directory.listDirectoryEntries())
  }

  companion object {
    private val smallLimits = TavoArchiveLimits(
      maxEntryBytes = SMALL_ENTRY_CAP,
      maxDatabaseBytes = SMALL_DATABASE_CAP,
      maxArchiveBytes = SMALL_ARCHIVE_CAP,
    )
  }
}

private fun streamingArchive(
  entry: TavoArchiveEntry,
  maxDatabaseBytes: Long,
  open: () -> ByteSource,
): TavoBackupArchive = object : TavoBackupArchive {
  override val info: TavoBackupInfo = checkNotNull(parseTavoBackupInfo(backupInfo().decodeToString()))
  override val entries: List<TavoArchiveEntry> = listOf(entry)
  override val maxDatabaseBytes: Long = maxDatabaseBytes

  override fun openEntry(entry: TavoArchiveEntry): OpenedFile = OpenedFile.Opened(open())

  override fun close() = Unit
}

private fun byteArraySource(bytes: ByteArray): ByteSource = object : ByteSource {
  private var offset = 0

  override fun read(into: ByteArray, offset: Int, length: Int): Int {
    if (this.offset >= bytes.size) return -1
    val count = minOf(length, bytes.size - this.offset)
    bytes.copyInto(into, offset, this.offset, this.offset + count)
    this.offset += count
    return count
  }

  override fun close() = Unit
}

private fun fileChangingAfterFirstOpen(first: ByteArray, later: ByteArray): PickedFile = object : PickedFile {
  private var opens = 0

  override val name: String = "shifting.tbk"

  override fun open(): OpenedFile = OpenedFile.Opened(byteArraySource(if (opens++ == 0) first else later))
}

private class UnreadableMiddleFile(private val file: SeekablePickedFile) : SeekablePickedFile, PickedFile by file {
  override fun openSeekable(): OpenedSeekableFile {
    val readable = assertIs<OpenedSeekableFile.Opened>(file.openSeekable()).source
    return OpenedSeekableFile.Opened(
      object : SeekableByteSource by readable {
        override fun readAt(position: Long, into: ByteArray, offset: Int, length: Int): Int {
          if (position in size / 4..size / 2) throw IOException("unreadable sector")
          return readable.readAt(position, into, offset, length)
        }
      },
    )
  }
}

private fun incompressibleBytes(): ByteArray = Random(seed = 1).nextBytes(64 * 1024)

private fun buildDeflateBombZip(bombEntryName: String, inflatedBytes: Long): ByteArray {
  val out = ByteArrayOutputStream()
  ZipOutputStream(out).use { zip ->
    zip.setLevel(Deflater.BEST_SPEED)
    zip.putNextEntry(ZipEntry("backup_info.txt"))
    zip.write(backupInfo())
    zip.closeEntry()

    zip.putNextEntry(ZipEntry(bombEntryName))
    val zeros = ByteArray(64 * 1024)
    var remaining = inflatedBytes
    while (remaining > 0L) {
      val chunk = minOf(zeros.size.toLong(), remaining).toInt()
      zip.write(zeros, 0, chunk)
      remaining -= chunk
    }
    zip.closeEntry()
  }
  return out.toByteArray()
}

private fun buildZip(vararg entries: Pair<String, ByteArray>): ByteArray {
  val out = ByteArrayOutputStream()
  ZipOutputStream(out).use { zip ->
    for ((name, bytes) in entries) {
      zip.putNextEntry(ZipEntry(name))
      zip.write(bytes)
      zip.closeEntry()
    }
  }
  return out.toByteArray()
}

private fun backupInfo(): ByteArray = """
  app_version: 1.15.0
  database_format: 2
  minimum_restore_version: 1.15.0
""".trimIndent().encodeToByteArray()
