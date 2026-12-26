package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.characters.CardFixtures
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.tavo.objectbox.FlatBufferTable
import dev.marzahn.gloriana.logic.tavo.objectbox.LmdbOpenResult
import dev.marzahn.gloriana.logic.tavo.objectbox.LmdbReader
import dev.marzahn.gloriana.logic.tavo.objectbox.ObjectBoxDatabase
import dev.marzahn.gloriana.logic.tavo.objectbox.readObjectBoxSchema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.ReadableByteChannel
import java.nio.channels.WritableByteChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val LMDB_MAGIC = 0xBEEFC0DE.toInt()
private const val LMDB_VERSION = 1
private const val PAGE_SIZE = 4096
private const val PAGE_HEADER_BYTES = 16
private const val NODE_HEADER_BYTES = 8
private const val FLAG_BRANCH = 0x01
private const val FLAG_LEAF = 0x02
private const val FLAG_BIGDATA = 0x01
private const val SHARED_VALUE_BYTES = 1000
private const val LISTINGS = 1000
private const val MODEL_ENTITY_PROPS_VOFF = 12
private const val MODEL_PROP_NAME_VOFF = 16
private val LONG_TEXT = "a".repeat(10_000)
private val RANGE_START = byteArrayOf(1)
private val RANGE_END = byteArrayOf(2)
private val LISTED_KEYS = (1..100).map { RANGE_START + it.toByte() }
private const val META_MAGIC_OFFSET = 16
private const val META_VERSION_OFFSET = 20
private const val META_PAGE_SIZE_OFFSET = 40
private const val META_MAIN_ROOT_OFFSET = 128
private const val META_LAST_PG_OFFSET = 136
private const val META_TXNID_OFFSET = 144

class TavoLmdbWalkTest {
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
  fun craftedCyclicBranchLmdbFailsImportQuicklyAsDamaged() = runTest {
    val tbk = writeBackup(
      "cyclic.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to buildCyclicFanOutLmdb()),
    )
    val outcome = harness.importer().import(tbk, neverAsked)
    assertEquals(ImportOutcome.Failed(TavoBackupProblem.Damaged), outcome)
    assertNoExtractLeftovers()
  }

  @Test
  fun cancellingImportDuringDatabaseScanStopsRemainingScans() = runTest {
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      repeat(200) { index ->
        addPersona(TavoPersonaRow(index + 1L, "Persona $index", "A ".repeat(40), avatar = ""))
      }
    }.build()
    val totalPages = dbBytes.size / PAGE_SIZE
    assertTrue(totalPages > 4)
    val dbFile = directory.resolve("cancel-scan.mdb")
    Files.write(dbFile, dbBytes)
    val tbk = writeBackup(
      "cancel-scan.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to dbBytes),
    )
    lateinit var job: Job
    val inPersonasScan = AtomicBoolean(false)
    val personaPageReads = AtomicInteger(0)
    val scanCompletedAfterCancel = AtomicBoolean(false)
    val outcome = AtomicReference<TavoBackupImportOutcome?>()
    val cancellingOpener = object : TavoDatabaseOpener {
      override suspend fun open(archive: TavoBackupArchive): TavoDatabaseOpenResult {
        val raw = FileChannel.open(dbFile, StandardOpenOption.READ)
        val counting = CountingFileChannel(raw) {
          if (inPersonasScan.get() && personaPageReads.incrementAndGet() == 2) {
            job.cancel()
          }
        }
        val opened = assertIs<LmdbOpenResult.Opened>(LmdbReader.open(counting))
        val schema = readObjectBoxSchema(opened.reader)
        val database = ObjectBoxDatabase(opened.reader, schema)
        return TavoDatabaseOpenResult.Opened(
          object : TavoDatabase by database {
            override suspend fun personas(): List<TavoPersonaRow> {
              inPersonasScan.set(true)
              return try {
                database.personas().also { scanCompletedAfterCancel.set(true) }
              } finally {
                inPersonasScan.set(false)
              }
            }
          },
        )
      }
    }

    job = launch {
      outcome.set(harness.importer(dbOpener = cancellingOpener).import(tbk, neverAsked))
    }
    job.join()
    assertTrue(job.isCancelled)
    assertNull(outcome.get())
    assertEquals(2, personaPageReads.get())
    assertFalse(scanCompletedAfterCancel.get())
    assertTrue(harness.chats.personas.repository.personas().first().none { it.fields.name.startsWith("Persona ") })
    assertNoExtractLeftovers()
  }

  @Test
  fun aValueListedManyTimesIsDamagedAndNeverReadTwice() = runTest {
    listOf("same key" to List(200) { 1L }, "different keys" to List(200) { it + 1L }).forEach { (listed, ids) ->
      val dbBytes = SyntheticObjectBoxBuilder().apply {
        addPersonasSharingOneValue(TavoPersonaRow(1L, "Persona", "A ".repeat(5000), avatar = ""), ids)
      }.build()
      val dbFile = directory.resolve("$listed.mdb")
      Files.write(dbFile, dbBytes)
      val tbk = writeBackup(
        "$listed.tbk",
        CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to dbBytes),
      )

      assertEquals(
        ImportOutcome.Failed(TavoBackupProblem.Damaged),
        harness.importer().import(tbk, neverAsked),
        listed,
      )
      val valueReads = overflowValueReadsUntilDamaged(dbFile) { reader ->
        reader.scanRange(ByteArray(0), null, checkCancelled = {}) { _, _ -> }
      }
      assertTrue(valueReads <= 1, "$listed: read $valueReads times")
      assertNoExtractLeftovers()
    }
  }

  @Test
  fun aSharedValueBehindABranchKeyOutOfOrderIsNeverReadTwice() = assertHiddenLeafIsDamaged(
    buildTwoLeafLmdb(
      scannedKeys = LISTED_KEYS,
      hiddenKeys = LISTED_KEYS,
      children = { scanned, hidden, empty ->
        listOf(ByteArray(0) to scanned, RANGE_END to empty, LISTED_KEYS.first() to hidden, byteArrayOf(-1) to empty)
      },
    ),
  )

  @Test
  fun aSharedValueBehindAnEntryPastTheRangeIsNeverReadTwice() = assertHiddenLeafIsDamaged(
    buildTwoLeafLmdb(
      scannedKeys = LISTED_KEYS + RANGE_END,
      hiddenKeys = LISTED_KEYS,
      children = { scanned, hidden, _ -> listOf(ByteArray(0) to scanned, LISTED_KEYS.first() to hidden) },
    ),
  )

  private fun assertHiddenLeafIsDamaged(dbBytes: ByteArray) {
    val dbFile = Files.write(directory.resolve("hidden-leaf.mdb"), dbBytes)
    val valueReads = overflowValueReadsUntilDamaged(dbFile) { reader ->
      val keys = mutableListOf<ByteArray>()
      reader.scanRange(RANGE_START, RANGE_END, checkCancelled = {}) { key, _ -> keys += key }
      keys.forEach(reader::get)
    }
    assertTrue(valueReads <= 1, "Read $valueReads times")
  }

  private fun overflowValueReadsUntilDamaged(dbFile: Path, read: (LmdbReader) -> Unit): Int {
    var valueReads = 0
    val counting = CountingFileChannel(FileChannel.open(dbFile, StandardOpenOption.READ)) { position ->
      if (position % PAGE_SIZE == PAGE_HEADER_BYTES.toLong()) valueReads++
    }
    assertIs<LmdbOpenResult.Opened>(LmdbReader.open(counting)).reader.use { reader ->
      assertFailsWith<CorruptObjectBoxException> { read(reader) }
    }
    return valueReads
  }

  @Test
  fun aSchemaListingOnePropertyManyTimesIsDamagedBeforeEveryListingIsDecoded() = runTest {
    assertRepeatedNameIsDamaged(distinctProperties = 1)
  }

  @Test
  fun aSchemaWhosePropertiesShareOneLongNameIsDamagedBeforeEveryPropertyIsDecoded() = runTest {
    assertRepeatedNameIsDamaged(distinctProperties = LISTINGS)
  }

  private suspend fun assertRepeatedNameIsDamaged(distinctProperties: Int) {
    val schema = schemaRepeatingProperties(LONG_TEXT, distinctProperties, LISTINGS)

    assertImportIsDamaged { addRawSchema(entityId = 99, schema) }
    var decoded = 0
    assertFailsWith<CorruptObjectBoxException> {
      FlatBufferTable.root(schema).tableVector(MODEL_ENTITY_PROPS_VOFF).forEach { property ->
        property.string(MODEL_PROP_NAME_VOFF)
        decoded++
      }
    }
    assertTrue(decoded < LISTINGS / 10, "Decoded $decoded times")
  }

  @Test
  fun aListThatRepeatsALongStringIsDamaged() = runTest {
    assertImportIsDamaged {
      addCharacter(characterRow(1L, "Aria").copy(tags = List(LISTINGS) { LONG_TEXT }))
    }
  }

  private suspend fun assertImportIsDamaged(content: SyntheticObjectBoxBuilder.() -> Unit) {
    assertEquals(
      ImportOutcome.Failed(TavoBackupProblem.Damaged),
      harness.importer().import(writeDatabaseBackup("repeating.tbk", content), neverAsked),
    )
    assertNoExtractLeftovers()
  }

  @Test
  fun aShortStringStoredOnceAndUsedSeveralTimesImports() = runTest {
    val greeting = "Hello there, traveller."
    val greetings = List(100) { greeting }
    val tbk = writeDatabaseBackup("shared-greeting.tbk") {
      addCharacter(characterRow(1L, "Aria").copy(firstMessage = greeting, alternateGreetings = greetings))
    }

    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(
      harness.importer().import(tbk, neverAsked),
    ).report

    val stored = harness.chats.characters.repository.storedCharacter(report.imported.single().id).first()
    assertEquals(greetings, assertIs<StoredCharacter.Readable>(stored).character.fields.alternateGreetings)
  }

  @Test
  fun cancellingWhileALongChatIsReadLeavesTheRestUnread() = runTest {
    assertCancelLeavesTheRestUnread {
      repeat(50) { addMessage(TavoMessageRow(100L + it, 10L, 0L, "Message $it", "", hidden = false)) }
    }
  }

  @Test
  fun cancellingWhileAMessagesManySwipesAreReadLeavesTheRestUnread() = runTest {
    assertCancelLeavesTheRestUnread {
      addMessage(TavoMessageRow(100L, 10L, 0L, "Message", "", hidden = false))
      repeat(50) {
        addMessageVariant(TavoMessageVariantRow(200L + it, 10L, 100L, it.toLong(), selected = false, "Swipe $it", ""))
      }
    }
  }

  private suspend fun TestScope.assertCancelLeavesTheRestUnread(content: SyntheticObjectBoxBuilder.() -> Unit) {
    val tbk = writeDatabaseBackup("cancel-chat-reads.tbk") {
      addCharacter(characterRow(1L, "Aria"))
      addConversation(TavoConversationRow(10L, "Long chat", 0L, 0L, listOf(1L), emptyList(), emptyList()))
      content()
    }
    lateinit var job: Job
    val reads = AtomicInteger(0)
    val cancelOnSecondRead = { if (reads.incrementAndGet() == 2) job.cancel() }
    val cancellingOpener = object : TavoDatabaseOpener {
      override suspend fun open(archive: TavoBackupArchive): TavoDatabaseOpenResult {
        val database = assertIs<TavoDatabaseOpenResult.Opened>(harness.databaseOpener.open(archive)).database
        return TavoDatabaseOpenResult.Opened(
          object : TavoDatabase by database {
            override fun readMessage(id: Long) = database.readMessage(id).also { cancelOnSecondRead() }

            override fun readMessageVariant(id: Long) = database.readMessageVariant(id).also { cancelOnSecondRead() }
          },
        )
      }
    }

    job = launch { harness.importer(dbOpener = cancellingOpener).import(tbk, duplicatesLeftOut) }
    job.join()

    assertTrue(job.isCancelled)
    assertEquals(2, reads.get())
    assertNoExtractLeftovers()
  }

  @Test
  fun cancellingImportWhileItsSchemaIsReadStopsIt() = runTest {
    val tbk = writeBackup(
      "cancel-schema.tbk",
      CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to SyntheticObjectBoxBuilder().build()),
    )
    lateinit var job: Job
    val schemaReadAfterCancel = AtomicBoolean(false)
    val cancellingOpener = object : TavoDatabaseOpener {
      override suspend fun open(archive: TavoBackupArchive): TavoDatabaseOpenResult {
        job.cancel()
        return harness.databaseOpener.open(archive).also { schemaReadAfterCancel.set(true) }
      }
    }

    job = launch { harness.importer(dbOpener = cancellingOpener).import(tbk, neverAsked) }
    job.join()

    assertTrue(job.isCancelled)
    assertFalse(schemaReadAfterCancel.get())
    assertNoExtractLeftovers()
  }

  @Test
  fun scanRangeStopsMidScanWhenCancelled() {
    val dbFile = directory.resolve("multi-page.mdb")
    val dbBytes = SyntheticObjectBoxBuilder().apply {
      repeat(200) { index ->
        addPersona(TavoPersonaRow(index + 1L, "Persona $index", "A ".repeat(40), avatar = ""))
      }
    }.build()
    Files.write(dbFile, dbBytes)
    val opened = assertIs<LmdbOpenResult.Opened>(LmdbReader.open(dbFile))
    opened.reader.use { reader ->
      var visited = 0
      assertFailsWith<CancellationException> {
        reader.scanRange(
          startInclusive = ByteArray(0),
          endExclusive = null,
          checkCancelled = { if (visited >= 3) throw CancellationException("cancelled mid-scan") },
        ) { _, _ ->
          visited++
        }
      }
      assertEquals(3, visited)
    }
  }

  @Test
  fun revisitedBranchPageThrowsCorruptObjectBoxInScanRange() {
    val dbFile = directory.resolve("revisited-branch.mdb")
    Files.write(dbFile, buildRevisitedBranchLmdb())
    val opened = assertIs<LmdbOpenResult.Opened>(LmdbReader.open(dbFile))
    opened.reader.use { reader ->
      assertFailsWith<CorruptObjectBoxException> {
        reader.scanRange(ByteArray(0), null, checkCancelled = {}) { _, _ -> }
      }
    }
  }

  private fun assertNoExtractLeftovers() {
    val leftovers = if (Files.isDirectory(harness.extracts.directory)) {
      harness.extracts.directory.listDirectoryEntries()
    } else {
      emptyList()
    }
    assertEquals(emptyList(), leftovers)
  }

  private fun writeDatabaseBackup(name: String, content: SyntheticObjectBoxBuilder.() -> Unit): DesktopPickedFile {
    val dbBytes = SyntheticObjectBoxBuilder().apply(content).build()
    return writeBackup(name, CardFixtures.zip("backup_info.txt" to backupInfo(), "objectbox/data.mdb" to dbBytes))
  }

  private fun writeBackup(name: String, bytes: ByteArray): DesktopPickedFile {
    val file = directory.resolve(name)
    Files.write(file, bytes)
    return DesktopPickedFile(file)
  }
}

private fun backupInfo(): ByteArray = """
  app_version: 1.15.0
  database_format: 2
  minimum_restore_version: 1.15.0
""".trimIndent().encodeToByteArray()

private fun buildCyclicFanOutLmdb(levels: Int = 30): ByteArray {
  val rootPage = 2L
  val leafPageNo = rootPage + levels
  val totalPages = (leafPageNo + 1).toInt()
  val pages = MutableList(totalPages) { ByteArray(PAGE_SIZE) }
  pages[0] = metaPage(pgno = 0L, rootPage = rootPage, lastPage = leafPageNo, txnid = 2L)
  pages[1] = metaPage(pgno = 1L, rootPage = rootPage, lastPage = leafPageNo, txnid = 1L)
  pages[rootPage.toInt()] = branchPage(
    pgno = rootPage,
    children = listOf(
      ByteArray(0) to (rootPage + 1),
      byteArrayOf(0x00, 0x01) to (rootPage + 1),
      byteArrayOf(0x00, 0x02) to rootPage,
    ),
  )
  for (pageNo in (rootPage + 1) until leafPageNo) {
    val next = pageNo + 1
    pages[pageNo.toInt()] = branchPage(
      pgno = pageNo,
      children = listOf(
        ByteArray(0) to next,
        byteArrayOf(0x00, 0x01) to next,
      ),
    )
  }
  pages[leafPageNo.toInt()] = leafPage(leafPageNo)
  return joinPages(pages)
}

private fun buildRevisitedBranchLmdb(): ByteArray {
  val pages = listOf(
    metaPage(pgno = 0L, rootPage = 2L, lastPage = 4L, txnid = 2L),
    metaPage(pgno = 1L, rootPage = 2L, lastPage = 4L, txnid = 1L),
    branchPage(
      pgno = 2L,
      children = listOf(
        ByteArray(0) to 3L,
        byteArrayOf(0x00, 0x01) to 3L,
      ),
    ),
    branchPage(pgno = 3L, children = listOf(ByteArray(0) to 4L)),
    leafPage(4L),
  )
  return joinPages(pages)
}

private fun buildTwoLeafLmdb(
  scannedKeys: List<ByteArray>,
  hiddenKeys: List<ByteArray>,
  children: (scanned: Long, hidden: Long, empty: Long) -> List<Pair<ByteArray, Long>>,
): ByteArray {
  val sharedValuePage = 6L
  val pages = listOf(
    metaPage(pgno = 0L, rootPage = 2L, lastPage = sharedValuePage, txnid = 2L),
    metaPage(pgno = 1L, rootPage = 2L, lastPage = sharedValuePage, txnid = 1L),
    branchPage(pgno = 2L, children = children(3L, 4L, 5L)),
    leafPage(pgno = 3L, keys = scannedKeys),
    leafPage(pgno = 4L, keys = hiddenKeys, sharedValuePage = sharedValuePage),
    leafPage(5L),
    ByteArray(PAGE_SIZE),
  )
  return joinPages(pages)
}

private fun leafPage(
  pgno: Long,
  keys: List<ByteArray> = emptyList(),
  sharedValuePage: Long? = null,
): ByteArray {
  val page = ByteArray(PAGE_SIZE)
  val buf = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
  var upper = PAGE_SIZE
  keys.forEachIndexed { index, key ->
    upper -= NODE_HEADER_BYTES + key.size + if (sharedValuePage == null) 0 else Long.SIZE_BYTES
    buf.putShort(PAGE_HEADER_BYTES + index * 2, upper.toShort())
    buf.putShort(upper + 6, key.size.toShort())
    key.copyInto(page, upper + NODE_HEADER_BYTES)
    if (sharedValuePage != null) {
      buf.putShort(upper, SHARED_VALUE_BYTES.toShort())
      buf.putShort(upper + 4, FLAG_BIGDATA.toShort())
      buf.putLong(upper + NODE_HEADER_BYTES + key.size, sharedValuePage)
    }
  }
  writePageHeader(page, pgno, FLAG_LEAF, PAGE_HEADER_BYTES + keys.size * 2, upper)
  return page
}

private fun metaPage(pgno: Long, rootPage: Long, lastPage: Long, txnid: Long): ByteArray {
  val page = ByteArray(PAGE_SIZE)
  val buf = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
  buf.putLong(0, pgno)
  buf.putInt(META_MAGIC_OFFSET, LMDB_MAGIC)
  buf.putInt(META_VERSION_OFFSET, LMDB_VERSION)
  buf.putInt(META_PAGE_SIZE_OFFSET, PAGE_SIZE)
  buf.putLong(META_MAIN_ROOT_OFFSET, rootPage)
  buf.putLong(META_LAST_PG_OFFSET, lastPage)
  buf.putLong(META_TXNID_OFFSET, txnid)
  return page
}

private fun branchPage(pgno: Long, children: List<Pair<ByteArray, Long>>): ByteArray {
  val page = ByteArray(PAGE_SIZE)
  val buf = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
  var upper = PAGE_SIZE
  val offsets = IntArray(children.size)
  for (index in children.indices) {
    val (sepKey, childPage) = children[index]
    val key = if (index == 0) ByteArray(0) else sepKey
    upper -= NODE_HEADER_BYTES + key.size
    offsets[index] = upper
    buf.putShort(upper, (childPage and 0xFFFFL).toShort())
    buf.putShort(upper + 2, ((childPage ushr 16) and 0xFFFFL).toShort())
    buf.putShort(upper + 4, ((childPage ushr 32) and 0xFFFFL).toShort())
    buf.putShort(upper + 6, key.size.toShort())
    key.copyInto(page, upper + NODE_HEADER_BYTES)
  }
  val lower = PAGE_HEADER_BYTES + children.size * 2
  writePageHeader(page, pgno, FLAG_BRANCH, lower, upper)
  offsets.forEachIndexed { index, offset -> buf.putShort(PAGE_HEADER_BYTES + index * 2, offset.toShort()) }
  return page
}

private fun writePageHeader(page: ByteArray, pgno: Long, flags: Int, lower: Int, upper: Int) {
  val buf = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
  buf.putLong(0, pgno)
  buf.putShort(8, 0)
  buf.putShort(10, flags.toShort())
  buf.putShort(12, lower.toShort())
  buf.putShort(14, upper.toShort())
}

private class CountingFileChannel(
  private val delegate: FileChannel,
  private val onPositionedRead: (position: Long) -> Unit,
) : FileChannel() {
  override fun read(dst: ByteBuffer, position: Long): Int {
    onPositionedRead(position)
    return delegate.read(dst, position)
  }

  override fun size(): Long = delegate.size()

  override fun implCloseChannel() = delegate.close()

  override fun read(dst: ByteBuffer): Int = error("unused")

  override fun read(dsts: Array<out ByteBuffer>, offset: Int, length: Int): Long = error("unused")

  override fun write(src: ByteBuffer): Int = error("unused")

  override fun write(srcs: Array<out ByteBuffer>, offset: Int, length: Int): Long = error("unused")

  override fun position(): Long = error("unused")

  override fun position(newPosition: Long): FileChannel = error("unused")

  override fun truncate(size: Long): FileChannel = error("unused")

  override fun force(metaData: Boolean) = error("unused")

  override fun transferTo(position: Long, count: Long, target: WritableByteChannel): Long = error("unused")

  override fun transferFrom(src: ReadableByteChannel, position: Long, count: Long): Long = error("unused")

  override fun write(src: ByteBuffer, position: Long): Int = error("unused")

  override fun map(mode: MapMode, position: Long, size: Long): MappedByteBuffer = error("unused")

  override fun lock(position: Long, size: Long, shared: Boolean): FileLock = error("unused")

  override fun tryLock(position: Long, size: Long, shared: Boolean): FileLock = error("unused")
}
