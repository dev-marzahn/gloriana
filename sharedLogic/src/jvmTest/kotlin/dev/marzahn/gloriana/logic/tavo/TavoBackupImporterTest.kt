package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.CardFixtures
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.ImportHold
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.files.GoneFile
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.logic.tasks.KeepAliveLosses
import dev.marzahn.gloriana.logic.tasks.TaskHold
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger
import java.util.zip.CRC32
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TavoBackupImporterTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var harness: TavoTestHarness
  private val library get() = harness.chats.characters

  @BeforeEach
  fun open() {
    harness = TavoTestHarness(directory)
  }

  @AfterEach
  fun close() = harness.close()

  private fun importer(characters: dev.marzahn.gloriana.logic.characters.CharacterRepository = library.repository) =
    harness.importer(characters = characters)

  @Test
  fun importsCharacterCardsFromSeekableAndSequentialBackups() = runTest {
    val tbkBytes = fixtureTbk()
    val seekableFile = writeBackup("tavo.tbk", tbkBytes)
    val importer = importer()
    val progress = mutableListOf<TaskProgress>()

    val outcome = importer.import(seekableFile, { error("unexpected duplicate") }) { progress += it.progress }

    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(listOf("alice.png", "imported/u1/bob.png"), report.imported.map { it.name })
    assertTrue(report.imported.all { it.kind == TavoItemKind.Character && !it.updated })
    assertEquals(emptyList(), report.skipped)
    assertEquals(
      listOf(
        TavoFailedItem("avatar.webp", TavoItemKind.Character, TavoItemFailure.Card(ImportFailure.NotACharacterCard)),
        TavoFailedItem("photo.jpg", TavoItemKind.Character, TavoItemFailure.Card(ImportFailure.NotACharacterCard)),
        TavoFailedItem(
          "broken.png",
          TavoItemKind.Character,
          TavoItemFailure.Card(ImportFailure.Damaged(DamagedAs.Png)),
        ),
      ),
      report.failed,
    )
    assertEquals(TaskProgress(done = 0, of = 5), progress.first())
    assertEquals(TaskProgress(done = 5, of = 5), progress.last())
    assertEquals(setOf("Alice", "Bob"), library.list().map { it.name }.toSet())
    assertEquals(emptyList(), library.stagingFiles())

    val sequentialDir = Files.createTempDirectory(directory, "sequential")
    CharacterLibrary(sequentialDir).use { sequentialLibrary ->
      val sequentialImporter = importer(sequentialLibrary.repository)
      val seqProgress = mutableListOf<TaskProgress>()
      val sequentialOutcome = sequentialImporter.import(CorpusFile("tavo.tbk", tbkBytes), { error("duplicate") }) {
        seqProgress += it.progress
      }
      val sequentialReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(sequentialOutcome).report
      assertEquals(report.imported.map { it.name }, sequentialReport.imported.map { it.name })
      assertEquals(report.failed, sequentialReport.failed)
      assertTrue(seqProgress.any { it.done == 0 && it.of > 0 })
    }
  }

  @Test
  fun refusesNewerDatabaseFormatOrRestoreVersionAndStoresNothing() = runTest {
    val importer = importer()
    val newerDb = writeBackup(
      "newer-db.tbk",
      CardFixtures.zip(
        "CharacterCards/alice.png" to cardPng("Alice", "Maker"),
        "backup_info.txt" to backupInfo(databaseFormat = 3, minimumRestoreVersion = "1.15.0"),
      ),
    )
    val newerVersion = writeBackup(
      "newer-version.tbk",
      CardFixtures.zip(
        "CharacterCards/alice.png" to cardPng("Alice", "Maker"),
        "backup_info.txt" to backupInfo(databaseFormat = 2, minimumRestoreVersion = "1.16.0"),
      ),
    )

    val dbOutcome = importer.import(newerDb, { error("asked") })
    val versionOutcome = importer.import(newerVersion, { error("asked") })

    assertEquals(
      ImportOutcome.Failed(TavoBackupProblem.NewerFormat(3, TavoVersion(listOf(1, 15, 0)))),
      dbOutcome,
    )
    assertEquals(
      ImportOutcome.Failed(TavoBackupProblem.NewerFormat(2, TavoVersion(listOf(1, 16, 0)))),
      versionOutcome,
    )
    assertEquals(emptyList(), library.list())
    assertEquals(emptySet(), library.storedFiles())
    assertEquals(emptyList(), library.stagingFiles())
  }

  @Test
  fun refusesMissingBackupInfoCorruptZipAndUnopenableFile() = runTest {
    val importer = importer()
    val noInfo = writeBackup("no-info.tbk", CardFixtures.zip("CharacterCards/alice.png" to cardPng("Alice", "Maker")))
    val corrupt = writeBackup("corrupt.tbk", "not a zip".toByteArray())
    val unsafeInfo = writeBackup(
      "unsafe-info.tbk",
      CardFixtures.zip("backup_info.txt" to ByteArray(2 * 1024 * 1024)),
    )

    assertEquals(
      ImportOutcome.Failed(TavoBackupProblem.NotATavoBackup),
      importer.import(noInfo, { error("asked") }),
    )
    assertEquals(
      ImportOutcome.Failed(TavoBackupProblem.Damaged),
      importer.import(corrupt, { error("asked") }),
    )
    assertEquals(
      ImportOutcome.Failed(TavoBackupProblem.Unsafe),
      importer.import(unsafeInfo, { error("asked") }),
    )
    assertEquals(
      ImportOutcome.Failed(TavoBackupProblem.CantBeOpened),
      importer.import(GoneFile("gone.tbk"), { error("asked") }),
    )
    assertEquals(emptyList(), library.list())
  }

  @Test
  fun handlesDuplicatesWithCopyUpdateAndCancel() = runTest {
    val existing = library.importedCharacter(CorpusFile("alice.png", cardPng("Alice", "Maker", description = "Old")))
    val importer = importer()
    val tbk = writeBackup(
      "dups.tbk",
      CardFixtures.zip(
        "CharacterCards/alice-cancel.png" to cardPng("Alice", "Maker", description = "Skip me"),
        "CharacterCards/alice-update.png" to cardPng("Alice", "Maker", description = "Updated"),
        "CharacterCards/alice-copy.png" to cardPng("Alice", "Maker", description = "Copy"),
        "backup_info.txt" to backupInfo(),
      ),
    )
    val answers = ArrayDeque(
      listOf(
        AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel),
        AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Update),
        AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy),
      ),
    )
    val asked = mutableListOf<AlreadyInLibrary>()

    val outcome = importer.import(tbk, { question ->
      asked += question
      answers.removeFirst()
    })

    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(3, asked.size)
    assertEquals(listOf(2, 1, 0), asked.map { it.filesLeftAfterThis })
    assertEquals(
      listOf(TavoSkippedItem("alice-cancel.png", TavoItemKind.Character, TavoSkipReason.DuplicateLeftOut)),
      report.skipped,
    )
    assertEquals(2, report.imported.size)
    assertEquals(existing.id, report.imported[0].id)
    assertTrue(report.imported[0].updated)
    assertFalse(report.imported[1].updated)
    assertEquals("Updated", library.character(existing.id).fields.description)
    assertEquals(2, library.list().size)
  }

  @Test
  fun cancelledMidImportLeavesEarlierCharactersIntact() = runTest {
    val secondCardReached = CompletableDeferred<Unit>()
    val releaseSecondCard = CompletableDeferred<Unit>()
    val holdDir = Files.createTempDirectory(directory, "cancel-mid")
    CharacterLibrary(
      holdDir,
      hold = ImportHold { name ->
        if (name == "second.png") {
          secondCardReached.complete(Unit)
          releaseSecondCard.await()
        }
      },
    ).use { holdLibrary ->
      val importer = importer(holdLibrary.repository)
      val tbk = writeBackup(
        "cancel.tbk",
        CardFixtures.zip(
          "CharacterCards/first.png" to cardPng("First", "Maker"),
          "CharacterCards/second.png" to cardPng("Second", "Maker"),
          "CharacterCards/third.png" to cardPng("Third", "Maker"),
          "backup_info.txt" to backupInfo(),
        ),
      )

      val job = async { importer.import(tbk, { error("asked") }) }
      withContext(Dispatchers.Default) { secondCardReached.await() }
      job.cancelAndJoin()

      assertEquals(listOf("First"), holdLibrary.list().map { it.name })
      assertEquals(emptyList(), holdLibrary.stagingFiles())
    }
  }

  @Test
  fun backgroundRunnerReportsProgressAndQuestions() = runTest {
    val existing = library.importedCharacter(CorpusFile("first.png", cardPng("First", "Maker")))
    val keepAlive = RecordingKeepAlive()
    val runner = TaskRunner(ApplicationScope(Dispatchers.Default) { throw AssertionError(it) }, keepAlive)
    val logged = mutableListOf<String>()
    val imports = TavoBackupImports(
      importer = importer(),
      runner = runner,
      log = ProblemLog { message, _ -> logged += message },
    )
    val tbk = writeBackup(
      "bg.tbk",
      CardFixtures.zip(
        "CharacterCards/first.png" to cardPng("First", "Maker", description = "New"),
        "CharacterCards/second.png" to cardPng("Second", "Maker"),
        "backup_info.txt" to backupInfo(),
      ),
    )

    val job = assertNotNull(imports.start(tbk))
    assertNull(imports.start(tbk))
    val asking = imports.state.first { it is ImportTaskState.Running && it.question != null }
    assertEquals(existing.id, assertIs<ImportTaskState.Running<Unit, TavoItemKind>>(asking).question?.existing?.id)
    imports.answer(AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Update))
    job.join()

    val finished = assertIs<ImportTaskState.Finished<Unit, TavoBackupImportReport, TavoBackupProblem>>(
      imports.state.value,
    )
    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(finished.outcome).report
    assertEquals(2, report.imported.size)
    assertEquals(emptyList(), logged)
    imports.dismiss()
    assertEquals(ImportTaskState.Idle, imports.state.value)
  }

  @Test
  fun backgroundRunnerReportsPartialResultsOnTimeout() = runTest {
    val secondReached = CompletableDeferred<Unit>()
    val holdDir = Files.createTempDirectory(directory, "timeout")
    CharacterLibrary(
      holdDir,
      hold = ImportHold { name ->
        if (name == "b.png") {
          secondReached.complete(Unit)
          CompletableDeferred<Unit>().await()
        }
      },
    ).use { holdLibrary ->
      val timeoutKeepAlive = RecordingKeepAlive()
      val timeoutScope = ApplicationScope(Dispatchers.Default) { throw AssertionError(it) }
      val timeoutRunner = TaskRunner(timeoutScope, timeoutKeepAlive)
      val timeoutImports = TavoBackupImports(
        importer = importer(holdLibrary.repository),
        runner = timeoutRunner,
        log = ProblemLog { _, _ -> },
      )
      val timeoutTbk = writeBackup(
        "timeout.tbk",
        CardFixtures.zip(
          "CharacterCards/a.png" to cardPng("Alpha", "Maker"),
          "CharacterCards/b.png" to cardPng("Beta", "Maker"),
          "backup_info.txt" to backupInfo(),
        ),
      )
      val timeoutJob = assertNotNull(timeoutImports.start(timeoutTbk))
      withContext(Dispatchers.Default) { secondReached.await() }
      checkNotNull(timeoutKeepAlive.losses).backgroundTimeRanOut()
      timeoutJob.join()

      val timedOutState = assertIs<ImportTaskState.Finished<Unit, TavoBackupImportReport, TavoBackupProblem>>(
        timeoutImports.state.value,
      )
      val timedOutReport = assertIs<ImportOutcome.Cut<TavoBackupImportReport>>(timedOutState.outcome).report
      assertEquals(listOf("a.png"), timedOutReport.imported.map { it.name })
      assertEquals(
        listOf(TavoFailedItem("b.png", TavoItemKind.Character, TavoItemFailure.BackgroundTimeRanOut)),
        timedOutReport.failed,
      )
      assertEquals(listOf("Alpha"), holdLibrary.list().map { it.name })
    }
  }

  @Test
  fun cancelledJobResetsStateSoAnotherImportCanStart() = runTest {
    val held = CompletableDeferred<Unit>()
    val holdDir = Files.createTempDirectory(directory, "cancel-restart")
    CharacterLibrary(
      holdDir,
      hold = ImportHold { name ->
        if (name == "slow.png") {
          held.complete(Unit)
          CompletableDeferred<Unit>().await()
        }
      },
    ).use { holdLibrary ->
      val runner = TaskRunner(ApplicationScope(Dispatchers.Default) { throw AssertionError(it) }, RecordingKeepAlive())
      val imports = TavoBackupImports(
        importer = importer(holdLibrary.repository),
        runner = runner,
        log = ProblemLog { _, _ -> },
      )
      val slowTbk = writeBackup(
        "slow.tbk",
        CardFixtures.zip(
          "CharacterCards/slow.png" to cardPng("Slow", "Maker"),
          "backup_info.txt" to backupInfo(),
        ),
      )
      val fastTbk = writeBackup(
        "fast.tbk",
        CardFixtures.zip(
          "CharacterCards/fast.png" to cardPng("Fast", "Maker"),
          "backup_info.txt" to backupInfo(),
        ),
      )

      val firstJob = assertNotNull(imports.start(slowTbk))
      withContext(Dispatchers.Default) { held.await() }
      firstJob.cancelAndJoin()
      assertEquals(ImportTaskState.Idle, imports.state.value)

      val secondJob = assertNotNull(imports.start(fastTbk))
      secondJob.join()
      val finished = assertIs<ImportTaskState.Finished<Unit, TavoBackupImportReport, TavoBackupProblem>>(
        imports.state.value,
      )
      val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(finished.outcome).report
      assertEquals(listOf("fast.png"), report.imported.map { it.name })
    }
  }

  @Test
  fun duplicateNormalizedPathsAreReportedOnSeekableAndSequentialPaths() = runTest {
    val tbkBytes = CardFixtures.zip(
      "CharacterCards/alice.png" to cardPng("Alice", "Maker"),
      "CharacterCards/./alice.png" to cardPng("AliceSecond", "Maker"),
      "backup_info.txt" to backupInfo(),
    )
    val importer = importer()

    val seekableOutcome = importer.import(writeBackup("dup-path.tbk", tbkBytes), { error("asked") })
    val seekableReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(seekableOutcome).report
    assertEquals(listOf("alice.png"), seekableReport.imported.map { it.name })
    assertEquals(
      listOf(TavoSkippedItem("alice.png", TavoItemKind.Character, TavoSkipReason.DuplicateArchiveEntry)),
      seekableReport.skipped,
    )

    val seqDir = Files.createTempDirectory(directory, "seq-dup-path")
    CharacterLibrary(seqDir).use { seqLibrary ->
      val seqImporter = importer(seqLibrary.repository)
      val seqOutcome = seqImporter.import(CorpusFile("dup-path.tbk", tbkBytes), { error("asked") })
      val seqReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(seqOutcome).report
      assertEquals(seekableReport.imported.map { it.name }, seqReport.imported.map { it.name })
      assertEquals(seekableReport.skipped, seqReport.skipped)
    }
  }

  @Test
  fun logsContainNoSecretOrChatText() = runTest {
    val secretMarker = "sk-live-PRIVATE-TAVO-MARKER-9981"
    val chatMarker = "PRIVATE-CHAT-TEXT-NEVER-LOG-7742"
    val logRecords = mutableListOf<String>()
    val rootLogger = Logger.getLogger("")
    val handler = object : Handler() {
      override fun publish(record: LogRecord) {
        logRecords += "${record.message.orEmpty()} ${record.thrown?.message.orEmpty()}"
      }

      override fun flush() = Unit

      override fun close() = Unit
    }
    rootLogger.addHandler(handler)
    try {
      val tbk = writeBackup(
        "privacy.tbk",
        CardFixtures.zip(
          "CharacterCards/secret.png" to cardPng("Hero", "Maker", description = "$secretMarker $chatMarker"),
          "CharacterCards/bad.png" to "$secretMarker $chatMarker".toByteArray(),
          "objectbox/data.mdb" to "$secretMarker $chatMarker".toByteArray(),
          "backup_info.txt" to backupInfo(),
        ),
      )
      val runner = TaskRunner(ApplicationScope(Dispatchers.Default) { throw AssertionError(it) }, RecordingKeepAlive())
      val problemLogs = mutableListOf<String>()
      val imports = TavoBackupImports(
        importer = importer(),
        runner = runner,
        log = ProblemLog { message, cause -> problemLogs += "$message ${cause.stackTraceToString()}" },
      )
      assertNotNull(imports.start(tbk)).join()

      val combined = (logRecords + problemLogs).joinToString("\n")
      assertFalse(combined.contains(secretMarker))
      assertFalse(combined.contains(chatMarker))
    } finally {
      rootLogger.removeHandler(handler)
    }
  }

  @Test
  fun readsZip64BackupArchive() = runTest {
    val zip64Bytes = buildZip64StoredArchive(
      "CharacterCards/alice.png" to cardPng("Zip64Alice", "Maker"),
      "backup_info.txt" to backupInfo(),
    )
    val file = writeBackup("zip64.tbk", zip64Bytes)
    val importer = importer()

    val outcome = importer.import(file, { error("asked") })

    val report = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(outcome).report
    assertEquals(listOf("alice.png"), report.imported.map { it.name })
    assertEquals(listOf("Zip64Alice"), library.list().map { it.name })
  }

  @Test
  fun charxImportReadsZip64ArchiveThroughSharedZipArchive() = runTest {
    val cardJson = """{"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"Zip64Charx"}}""".toByteArray()
    val zip64Charx = buildZip64StoredArchive("card.json" to cardJson)

    val imported = library.importedCharacter(CorpusFile("zip64.charx", zip64Charx))

    assertEquals("Zip64Charx", imported.fields.name)
  }

  @Test
  fun unsafeEntriesFailAloneUnderCharacterCardsAndAreIgnoredElsewhere() = runTest {
    val tbkBytes = CardFixtures.zip(
      "../outside.txt" to "ignored".toByteArray(),
      "themes/zeros.bin" to ByteArray(2 * 1024 * 1024),
      "CharacterCards/alice.png" to cardPng("Alice", "Maker"),
      "CharacterCards/bomb.png" to ByteArray(2 * 1024 * 1024),
      "CharacterCards/../../escape.png" to cardPng("Escaped", "Maker"),
      "backup_info.txt" to backupInfo(),
    )
    val importer = importer()

    val seekableOutcome = importer.import(writeBackup("mixed-unsafe.tbk", tbkBytes), { error("asked") })
    val seekableReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(seekableOutcome).report
    assertEquals(listOf("alice.png"), seekableReport.imported.map { it.name })
    assertEquals(
      listOf(
        TavoFailedItem("bomb.png", TavoItemKind.Character, TavoItemFailure.Card(ImportFailure.Unsafe)),
        TavoFailedItem(
          "../../escape.png",
          TavoItemKind.Character,
          TavoItemFailure.Card(ImportFailure.Unsafe),
        ),
      ),
      seekableReport.failed,
    )

    val seqDir = Files.createTempDirectory(directory, "seq-unsafe")
    CharacterLibrary(seqDir).use { seqLibrary ->
      val seqImporter = importer(seqLibrary.repository)
      val seqOutcome = seqImporter.import(CorpusFile("mixed-unsafe.tbk", tbkBytes), { error("asked") })
      val seqReport = assertIs<ImportOutcome.Completed<TavoBackupImportReport>>(seqOutcome).report
      assertEquals(seekableReport.imported.map { it.name }, seqReport.imported.map { it.name })
      assertEquals(seekableReport.failed, seqReport.failed)
    }
  }

  private fun fixtureTbk(): ByteArray = CardFixtures.zip(
    "vectors.sqlite" to ByteArray(28_672),
    "objectbox/lock.mdb" to ByteArray(8_192),
    "CharacterCards/alice.png" to cardPng("Alice", "Maker"),
    "CharacterCards/imported/u1/bob.png" to cardPng("Bob", "Maker"),
    "CharacterCards/avatar.webp" to "RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray(),
    "CharacterCards/photo.jpg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()),
    "CharacterCards/broken.png" to byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0, 0),
    "themes/dark.json" to "{}".toByteArray(),
    "plugins/p/en.json" to "{}".toByteArray(),
    "backup_info.txt" to backupInfo(),
  )

  private fun writeBackup(name: String, bytes: ByteArray): PickedFile {
    val path = directory.resolve(name)
    Files.write(path, bytes)
    return DesktopPickedFile(path)
  }

  private fun backupInfo(databaseFormat: Int = 2, minimumRestoreVersion: String = "1.15.0"): ByteArray = """
    timestamp: 2026-12-08T13:37:02.033314Z
    app_version: 1.15.0
    database_format: $databaseFormat
    minimum_restore_version: $minimumRestoreVersion
    plugins_included: true
    description: Tavo App data backup
    themes_included: true
  """.trimIndent().toByteArray()

  private fun cardPng(name: String, creator: String, description: String = "A character."): ByteArray {
    val json = buildJsonObject {
      put("spec", "chara_card_v3")
      put("spec_version", "3.0")
      putJsonObject("data") {
        put("name", name)
        put("creator", creator)
        put("description", description)
      }
    }
    return CardFixtures.png(CardFixtures.image(red = 120, green = 80, blue = 40), "ccv3" to CardFixtures.base64(json))
  }
}

private class RecordingKeepAlive : KeepAlive {
  var losses: KeepAliveLosses? = null

  override suspend fun start(shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses) {
    this.losses = losses
  }

  override fun stop() = Unit

  override fun holdWhileRunning(): TaskHold = TaskHold { }
}

private fun buildZip64StoredArchive(vararg entries: Pair<String, ByteArray>): ByteArray {
  val out = ByteArrayOutputStream()
  val central = ByteArrayOutputStream()
  for ((name, data) in entries) {
    val nameBytes = name.toByteArray(Charsets.UTF_8)
    val crc = CRC32().apply { update(data) }.value.toInt()
    val localOffset = out.size().toLong()
    out.write(localHeader(nameBytes.size, data.size, crc))
    out.write(nameBytes)
    out.write(data)
    val extra = zip64Extra(data.size.toLong(), localOffset)
    central.write(centralHeader(nameBytes.size, extra.size, crc))
    central.write(nameBytes)
    central.write(extra)
  }
  val cdOffset = out.size().toLong()
  val cdBytes = central.toByteArray()
  out.write(cdBytes)
  val zip64EocdOffset = out.size().toLong()
  out.write(zip64EndOfDirectory(entries.size.toLong(), cdBytes.size.toLong(), cdOffset))
  out.write(zip64Locator(zip64EocdOffset))
  out.write(zip64StandardEocd())
  return out.toByteArray()
}

private fun localHeader(nameLength: Int, size: Int, crc: Int): ByteArray =
  ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN).apply {
    putInt(0x04034b50)
    putShort(45)
    putShort(0)
    putShort(0)
    putShort(0)
    putShort(0)
    putInt(crc)
    putInt(size)
    putInt(size)
    putShort(nameLength.toShort())
    putShort(0)
  }.array()

private fun zip64Extra(size: Long, localOffset: Long): ByteArray =
  ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN).apply {
    putShort(0x0001)
    putShort(24)
    putLong(size)
    putLong(size)
    putLong(localOffset)
  }.array()

private fun centralHeader(nameLength: Int, extraLength: Int, crc: Int): ByteArray =
  ByteBuffer.allocate(46).order(ByteOrder.LITTLE_ENDIAN).apply {
    putInt(0x02014b50)
    putShort(45)
    putShort(45)
    putShort(0)
    putShort(0)
    putShort(0)
    putShort(0)
    putInt(crc)
    putInt(-1)
    putInt(-1)
    putShort(nameLength.toShort())
    putShort(extraLength.toShort())
    putShort(0)
    putShort(0)
    putShort(0)
    putInt(0)
    putInt(-1)
  }.array()

private fun zip64EndOfDirectory(count: Long, cdSize: Long, cdOffset: Long): ByteArray =
  ByteBuffer.allocate(56).order(ByteOrder.LITTLE_ENDIAN).apply {
    putInt(0x06064b50)
    putLong(44)
    putShort(45)
    putShort(45)
    putInt(0)
    putInt(0)
    putLong(count)
    putLong(count)
    putLong(cdSize)
    putLong(cdOffset)
  }.array()

private fun zip64Locator(zip64EocdOffset: Long): ByteArray =
  ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN).apply {
    putInt(0x07064b50)
    putInt(0)
    putLong(zip64EocdOffset)
    putInt(1)
  }.array()

private fun zip64StandardEocd(): ByteArray =
  ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN).apply {
    putInt(0x06054b50)
    putShort(0)
    putShort(0)
    putShort(-1)
    putShort(-1)
    putInt(-1)
    putInt(-1)
    putShort(0)
  }.array()
