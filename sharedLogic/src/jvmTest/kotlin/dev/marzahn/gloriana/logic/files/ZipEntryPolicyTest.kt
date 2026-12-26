package dev.marzahn.gloriana.logic.files

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.assets.AssetStore
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.bulkimport.BulkImportProblem
import dev.marzahn.gloriana.logic.bulkimport.BulkZipEntryUnsafeException
import dev.marzahn.gloriana.logic.bulkimport.BulkZipOpenResult
import dev.marzahn.gloriana.logic.bulkimport.JvmBulkZipOpener
import dev.marzahn.gloriana.logic.characters.CardFileRead
import dev.marzahn.gloriana.logic.characters.CardFixtures.zip
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.SizeLimit
import dev.marzahn.gloriana.logic.characters.files.JvmCardReader
import dev.marzahn.gloriana.logic.files.ArchiveRead.Refused
import dev.marzahn.gloriana.logic.files.ArchiveRead.Took
import dev.marzahn.gloriana.logic.regexscripts.import.JvmRegexZipReader
import dev.marzahn.gloriana.logic.regexscripts.import.RegexSetZipImportFailure
import dev.marzahn.gloriana.logic.regexscripts.import.RegexZipEntry
import dev.marzahn.gloriana.logic.regexscripts.import.RegexZipReadResult
import dev.marzahn.gloriana.logic.tavo.JvmTavoBackupOpener
import dev.marzahn.gloriana.logic.tavo.TavoBackupOpenResult
import dev.marzahn.gloriana.logic.tavo.TavoBackupProblem
import dev.marzahn.gloriana.logic.testing.HeavySlow
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val CARD = "card.json"
private const val OFFENDER = "offender.txt"
private const val MEGABYTE = 1024 * 1024

private val cardNamingTheOffender = """
  {
    "spec": "chara_card_v3",
    "spec_version": "3.0",
    "data": {
      "name": "Wren",
      "assets": [{"type": "icon", "uri": "embeded://$OFFENDER", "name": "main", "ext": "png"}]
    }
  }
""".trimIndent().encodeToByteArray()

private val harmless = listOf(
  CARD to cardNamingTheOffender,
  "backup_info.txt" to "app_version: 1.15.0\ndatabase_format: 2\nminimum_restore_version: 1.15.0".encodeToByteArray(),
  "notes/tides.txt" to "Six bells.".encodeToByteArray(),
)

private val harmlessNames = harmless.names()
private val onlyTheCard = setOf(CARD)

class ZipEntryPolicyTest {
  @TempDir
  lateinit var directory: Path

  @TestFactory
  fun noReaderTakesAnOffendingEntry() = checksOf(entryCases() + entryCountCases() + sizeCases())

  @HeavySlow
  @TestFactory
  fun tavoReadersTakeNoMoreThanTheirEntryLimit() = checksOf(tavoEntryCountCases())

  private fun checksOf(cases: List<ArchiveCase>) = cases.flatMap { case ->
    case.expectations.map { expectation ->
      DynamicTest.dynamicTest("${expectation.reader.name}: ${case.name}") { expectation.check(case.archive) }
    }
  }

  private fun entryCases() = listOf(
    ArchiveCase(
      name = "a harmless archive",
      archive = zip(*harmless.toTypedArray()),
      charx takes onlyTheCard,
      bulk takes harmlessNames,
      regex takes harmlessNames,
      seekableTavo takes harmlessNames,
      streamedTavo takes harmlessNames,
    ),
    ArchiveCase(
      name = "an entry that leaves the target",
      archive = harmlessWith("../$OFFENDER" to "escaped".encodeToByteArray()),
      charx refuses ImportFailure.Unsafe,
      bulk refuses BulkImportProblem.Unsafe,
      regex takes harmlessNames,
      seekableTavo takes harmlessNames,
      streamedTavo takes harmlessNames,
    ),
    ArchiveCase(
      name = "a bomb",
      archive = harmlessWith(OFFENDER to ByteArray(2 * MEGABYTE)),
      charx refuses ImportFailure.Unsafe,
      bulk refuses BulkImportProblem.Unsafe,
      regex takes harmlessNames,
      seekableTavo takes harmlessNames,
      streamedTavo takes harmlessNames,
    ),
  )

  private fun entryCountCases(): List<ArchiveCase> {
    val tenThousand = harmlessPaddedTo(10_000)
    return listOf(
      ArchiveCase(
        name = "exactly 10,000 entries",
        archive = stored(tenThousand),
        charx takes onlyTheCard,
        bulk takes tenThousand.names(),
        regex takes tenThousand.names(),
      ),
      ArchiveCase(
        name = "more than 10,000 entries",
        archive = stored(harmlessPaddedTo(10_001)),
        charx refuses ImportFailure.TooLarge(SizeLimit.ZipEntryCount),
        bulk refuses BulkImportProblem.TooManyEntries,
        regex refuses RegexSetZipImportFailure.Unsafe,
      ),
      ArchiveCase(
        name = "a few entries that claim to be two billion",
        archive = ZipFixtures.claimEntryCount(zip(*harmless.toTypedArray()), entryCount = 2_000_000_000),
        charx refuses ImportFailure.Damaged(DamagedAs.Zip),
        bulk refuses BulkImportProblem.Damaged,
        regex refuses RegexSetZipImportFailure.Damaged,
        seekableTavo refuses TavoBackupProblem.Damaged,
      ),
    )
  }

  private fun tavoEntryCountCases(): List<ArchiveCase> {
    val hundredThousand = harmlessPaddedTo(100_000)
    return listOf(
      ArchiveCase(
        name = "exactly 100,000 entries",
        archive = stored(hundredThousand),
        seekableTavo takes hundredThousand.names(),
        streamedTavo takes hundredThousand.names(),
      ),
      ArchiveCase(
        name = "more than 100,000 entries",
        archive = stored(harmlessPaddedTo(100_001)),
        seekableTavo refuses TavoBackupProblem.Unsafe,
        streamedTavo refuses TavoBackupProblem.Unsafe,
      ),
    )
  }

  private fun sizeCases() = listOf(
    ArchiveCase(
      name = "an entry that unpacks past its declared size",
      archive = ZipFixtures.withUnderstatedEntry(harmless, OFFENDER to ByteArray(200_000), declaredSize = 10),
      charx refuses ImportFailure.Unsafe,
      bulk takes harmlessNames,
      regex takes harmlessNames,
      seekableTavo takes harmlessNames,
      streamedTavo refuses TavoBackupProblem.Unsafe,
    ),
    ArchiveCase(
      name = "an entry that declares more than its cap",
      archive = ZipFixtures.declareSizes(
        harmlessWith(OFFENDER to ByteArray(16)),
        entryName = OFFENDER,
        size = 600L * MEGABYTE,
        compressedSize = 10L * MEGABYTE,
      ),
      charx refuses ImportFailure.TooLarge(SizeLimit.ZipEntrySize),
      bulk takes harmlessNames,
      regex takes harmlessNames,
      seekableTavo refuses TavoBackupProblem.Unsafe,
    ),
  )

  private val charx = ArchiveReader<ImportFailure>("CHARX") { bytes ->
    val reader = JvmCardReader(AssetStore(LibraryDirectory { directory }), ProblemLog { _, _ -> })
    when (val read = reader.read(InMemoryPickedFile("wren.charx", bytes))) {
      is CardFileRead.Card -> Took(onlyTheCard)
      is CardFileRead.Failed -> Refused(read.reason)
    }
  }

  private val bulk = ArchiveReader<BulkImportProblem>("bulk") { bytes ->
    when (val opened = JvmBulkZipOpener().open(InMemoryPickedFile("bulk.zip", bytes))) {
      is BulkZipOpenResult.Failed -> Refused(opened.problem)
      is BulkZipOpenResult.Opened -> opened.entries.use { archive ->
        val taken = archive.entries.filter { !it.oversizedEntry && readsToItsEnd(it.file.open()) }
        Took(taken.map { it.relativePath }.toSet())
      }
    }
  }

  private val regex = ArchiveReader<RegexSetZipImportFailure>("regex") { bytes ->
    when (val read = JvmRegexZipReader().read(InMemoryPickedFile("rules.zip", bytes))) {
      is RegexZipReadResult.Failed -> Refused(read.reason)
      is RegexZipReadResult.Read -> Took(read.entries.filterIsInstance<RegexZipEntry.Text>().map { it.name }.toSet())
    }
  }

  private val seekableTavo = ArchiveReader<TavoBackupProblem>("seekable Tavo") { bytes ->
    readTavo(DesktopPickedFile(Files.write(directory.resolve("backup.tbk"), bytes)))
  }

  private val streamedTavo = ArchiveReader<TavoBackupProblem>("streamed Tavo") { bytes ->
    readTavo(InMemoryPickedFile("backup.tbk", bytes))
  }

  private fun readTavo(file: PickedFile): ArchiveRead<TavoBackupProblem> =
    when (val opened = JvmTavoBackupOpener().open(file)) {
      is TavoBackupOpenResult.Failed -> Refused(opened.problem)
      is TavoBackupOpenResult.Opened -> opened.archive.use { archive ->
        val taken = archive.entries.filter { !it.unsafe && readsToItsEnd(archive.openEntry(it)) }
        Took(taken.mapNotNull { it.path }.toSet())
      }
    }
}

private class ArchiveCase(val name: String, val archive: ByteArray, vararg val expectations: Expectation<*>)

private class Expectation<Failure>(val reader: ArchiveReader<Failure>, private val expected: ArchiveRead<Failure>) {
  fun check(archive: ByteArray) = assertEquals(expected, reader.read(archive))
}

private class ArchiveReader<Failure>(val name: String, val read: (ByteArray) -> ArchiveRead<Failure>) {
  infix fun takes(names: Set<String>) = Expectation(this, Took(names))

  infix fun refuses(reason: Failure) = Expectation(this, Refused(reason))
}

private sealed interface ArchiveRead<out Failure> {
  data class Took(val names: Set<String>) : ArchiveRead<Nothing>

  data class Refused<Failure>(val reason: Failure) : ArchiveRead<Failure>
}

private fun harmlessWith(offender: Pair<String, ByteArray>): ByteArray = zip(*harmless.toTypedArray(), offender)

private fun harmlessPaddedTo(entryCount: Int): List<Pair<String, ByteArray>> =
  harmless + List(entryCount - harmless.size) { "filler/$it.txt" to ByteArray(0) }

private fun stored(entries: List<Pair<String, ByteArray>>): ByteArray =
  zip(*entries.toTypedArray(), method = ZipEntry.STORED)

private fun List<Pair<String, ByteArray>>.names(): Set<String> = map { it.first }.toSet()

private fun readsToItsEnd(opened: OpenedFile): Boolean = try {
  assertIs<OpenedFile.Opened>(opened).source.use { source ->
    assertIs<LimitedRead.Read>(readWithin(Long.MAX_VALUE, source::read))
  }
  true
} catch (_: EntryLargerThanDeclared) {
  false
} catch (_: BulkZipEntryUnsafeException) {
  false
}
