package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.CardFixtures
import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.ImporterCorpus
import dev.marzahn.gloriana.logic.debug.FaultInjected
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.files.FailingToReadFile
import dev.marzahn.gloriana.logic.files.InMemoryPickedFile
import dev.marzahn.gloriana.logic.files.JSON_FILE_LIMIT_BYTES
import dev.marzahn.gloriana.logic.files.ZipFixtures
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.tasks.scheduledTaskRunner
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BulkImportCorpusTest {
  @TempDir
  lateinit var tempDir: Path

  @Test
  fun folderOfMixedCorpusImportsEveryKindAndNamesEachFailure() = runTest {
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-folder")).use { harness ->
      val folder = writeFolder(tempDir, "mixed-corpus", mixedCorpusFiles())

      val outcome = harness.importer.import(
        BulkImportSource.Folder(folder),
        alwaysAnswer(AlreadyInLibraryChoice.Copy),
      )

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      assertMixedCorpusResult(completed.report, expectedLooseSetName = "mixed-corpus", harness = harness)
    }
  }

  @Test
  fun zipOfMixedCorpusImportsEveryKindAndNamesEachFailure() = runTest {
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-zip")).use { harness ->
      val zip = writeZipFile(tempDir, "mixed-corpus.zip", mixedCorpusFiles())

      val outcome = harness.importer.import(
        BulkImportSource.Zip(zip),
        alwaysAnswer(AlreadyInLibraryChoice.Copy),
      )

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      assertMixedCorpusResult(completed.report, expectedLooseSetName = "mixed-corpus", harness = harness)
    }
  }

  @Test
  fun nestedRegexZipWithInvalidEntryImportsValidScriptsAndNamesInvalidEntry() = runTest {
    val nestedRegexZip = CardFixtures.zip(
      "a.json" to BulkTestFixtures.regexFirstJson,
      "b.json" to """{"foo":1}""".encodeToByteArray(),
    )
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-regex-zip")).use { harness ->
      val folder = writeFolder(tempDir, "regex-folder", mapOf("rules.zip" to nestedRegexZip))
      val outcome = harness.importer.import(
        BulkImportSource.Folder(folder),
        alwaysAnswer(AlreadyInLibraryChoice.Copy),
      )

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      val regexSet = harness.regexSets.all().single()
      assertEquals("rules", regexSet.name)
      assertEquals(listOf("Strip stage whispers"), regexSet.scripts.map { it.scriptName })
      val failure = completed.report.failed.single()
      assertEquals("rules.zip/b.json", failure.path)
      assertEquals(BulkItemKind.RegexSet, failure.kind)
      assertEquals(BulkFileFailure.NotSupported, failure.reason)
    }
  }

  @Test
  fun oversizedNonCardJsonReportsJsonFileSizeLimit() = runTest {
    val padding = "a".repeat(JSON_FILE_LIMIT_BYTES.toInt() + 16)
    val oversizedJson = """{"name":"Huge","content":"$padding"}""".encodeToByteArray()
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-oversized-json")).use { harness ->
      val folder = writeFolder(tempDir, "oversized", mapOf("big-lorebook.json" to oversizedJson))
      val outcome = harness.importer.import(
        BulkImportSource.Folder(folder),
        alwaysAnswer(AlreadyInLibraryChoice.Copy),
      )

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      val failure = completed.report.failed.single()
      assertEquals("big-lorebook.json", failure.path)
      assertEquals(BulkFileFailure.TooLarge(BulkSizeLimit.JsonFile), failure.reason)
    }
  }

  @Test
  fun desktopPickedFolderSkipsSymlinkedDirectoriesWithoutLooping() {
    val root = Files.createTempDirectory(tempDir, "symlink-root")
    val sub = Files.createDirectories(root.resolve("sub"))
    Files.write(sub.resolve("mara.png"), ImporterCorpus.ccv3PngFile.bytes)
    val outside = Files.createTempDirectory(tempDir, "outside-tree")
    Files.write(outside.resolve("secret.json"), BulkTestFixtures.lorebookJson)
    Files.createSymbolicLink(sub.resolve("loop"), root)
    Files.createSymbolicLink(root.resolve("escape"), outside)

    val listed = assertIs<ListedFolder.Listed>(DesktopPickedFolder(root).listFiles())

    assertEquals(listOf("sub/mara.png"), listed.files.map { it.relativePath })
    assertEquals(emptyList(), listed.unreadableSubfolders)
  }

  @Test
  fun unreadableSubfolderIsReportedAsNamedFailureWhileRestImports() = runTest {
    val root = Files.createTempDirectory(tempDir, "unreadable-sub")
    Files.write(root.resolve("mara.png"), ImporterCorpus.ccv3PngFile.bytes)
    val locked = Files.createDirectories(root.resolve("locked-sub"))
    Files.write(locked.resolve("hidden.json"), BulkTestFixtures.lorebookJson)
    val readablePerms = Files.getPosixFilePermissions(locked)
    try {
      Files.setPosixFilePermissions(locked, emptySet<PosixFilePermission>())
      if (Files.isReadable(locked)) return@runTest
      BulkImportHarness(Files.createTempDirectory(tempDir, "db-unreadable-sub")).use { harness ->
        val outcome = harness.importer.import(
          BulkImportSource.Folder(DesktopPickedFolder(root)),
          alwaysAnswer(AlreadyInLibraryChoice.Copy),
        )
        val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
        assertEquals(1, harness.characters.list().size)
        val failure = completed.report.failed.single()
        assertEquals("locked-sub", failure.path)
        assertEquals(BulkFileFailure.CantBeOpened, failure.reason)
      }
    } finally {
      Files.setPosixFilePermissions(locked, readablePerms)
    }
  }

  @Test
  fun aFileThatFailsWhileReadCantBeOpenedAndLeavesOneEntry() = runTest {
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-unplugged")).use { harness ->
      val folder = object : PickedFolder {
        override val name = "unplugged"

        override fun listFiles() =
          ListedFolder.Listed(listOf(FolderFile("mara.png", FailingToReadFile("mara.png"))))
      }

      val (outcome, fallbacks) = importRecordingFallbacks(harness, BulkImportSource.Folder(folder))

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      assertEquals(BulkFileFailure.CantBeOpened, completed.report.failed.single().reason)
      assertContains(fallbacks.single(), "java.io.IOException\n")
    }
  }

  @Test
  fun damagedAndUnsafeZipEntriesAreNamedAndLeaveNoEntry() = runTest {
    val zip = CardFixtures.zip(
      "damaged.json" to BulkTestFixtures.lorebookJson,
      "unsafe.json" to BulkTestFixtures.lorebookJson,
    )
    val archive = ZipFixtures.declareSizes(
      ZipFixtures.corruptCentralCrc(zip, "damaged.json"),
      entryName = "unsafe.json",
      size = 10,
    )
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-zip-entries")).use { harness ->
      val source = BulkImportSource.Zip(InMemoryPickedFile("entries.zip", archive))

      val (outcome, fallbacks) = importRecordingFallbacks(harness, source)

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      assertEquals(
        mapOf(
          "damaged.json" to BulkFileFailure.Damaged(DamagedAs.Zip),
          "unsafe.json" to BulkFileFailure.Unsafe,
        ),
        completed.report.failed.associate { it.path to it.reason },
      )
      assertEquals(emptyList(), fallbacks)
    }
  }

  @Test
  fun wholeSourceFailuresStoreNothing() = runTest {
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-whole")).use { harness ->
      val emptyDir = Files.createTempDirectory(tempDir, "empty-folder")
      assertEquals(
        ImportOutcome.Failed(BulkImportProblem.Empty),
        harness.importer.import(
          BulkImportSource.Folder(DesktopPickedFolder(emptyDir)),
          alwaysAnswer(AlreadyInLibraryChoice.Copy),
        ),
      )

      val missingFolder = DesktopPickedFolder(tempDir.resolve("does-not-exist"))
      assertEquals(
        ImportOutcome.Failed(BulkImportProblem.CantBeOpened),
        harness.importer.import(BulkImportSource.Folder(missingFolder), alwaysAnswer(AlreadyInLibraryChoice.Copy)),
      )

      val damagedZip = InMemoryPickedFile("broken.zip", "not a zip".encodeToByteArray())
      assertEquals(
        ImportOutcome.Failed(BulkImportProblem.Damaged),
        harness.importer.import(BulkImportSource.Zip(damagedZip), alwaysAnswer(AlreadyInLibraryChoice.Copy)),
      )

      assertEquals(
        ImportOutcome.Failed(BulkImportProblem.CantBeOpened),
        harness.importer.import(
          BulkImportSource.Zip(FailingToReadFile("unplugged.zip")),
          alwaysAnswer(AlreadyInLibraryChoice.Copy),
        ),
      )

      val traversalZip = InMemoryPickedFile(
        "escape.zip",
        CardFixtures.zip("../escape.txt" to "bad".encodeToByteArray()),
      )
      assertEquals(
        ImportOutcome.Failed(BulkImportProblem.Unsafe),
        harness.importer.import(BulkImportSource.Zip(traversalZip), alwaysAnswer(AlreadyInLibraryChoice.Copy)),
      )

      val tooManyEntries = (0..10_000).map { "f$it.txt" to ByteArray(0) }.toTypedArray()
      val hugeZip = InMemoryPickedFile("huge.zip", CardFixtures.zip(*tooManyEntries))
      assertEquals(
        ImportOutcome.Failed(BulkImportProblem.TooManyEntries),
        harness.importer.import(BulkImportSource.Zip(hugeZip), alwaysAnswer(AlreadyInLibraryChoice.Copy)),
      )

      assertEquals(emptyList(), harness.characters.list())
    }
  }

  @Test
  fun savepointRollsBackOnlyTheFailingItemInsideABatchOfFifty() = runTest {
    var insertCalls = 0
    val faults = Faults { point ->
      if (point == CharacterWritePoint.InsertRowWritten && ++insertCalls == 2) {
        throw FaultInjected(point)
      }
    }
    BulkImportHarness(
      Files.createTempDirectory(tempDir, "db-savepoint"),
      faults = faults,
      workerCount = 1,
      batchSize = 50,
    ).use { harness ->
      val folder = writeFolder(
        tempDir,
        "batch-savepoint",
        mapOf(
          "01-mara.png" to ImporterCorpus.ccv3PngFile.bytes,
          "02-tamsin.charx" to ImporterCorpus.charx.bytes,
          "03-bram.json" to ImporterCorpus.ccv1Json.bytes,
          "04-lore.json" to BulkTestFixtures.lorebookJson,
        ),
      )

      val outcome = harness.importer.import(
        BulkImportSource.Folder(folder),
        alwaysAnswer(AlreadyInLibraryChoice.Copy),
      )

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      assertEquals(2, harness.characters.list().size)
      assertEquals(1, harness.lorebooks.lorebooks().first().size)
      assertEquals(1, completed.report.failed.size)
      assertEquals(BulkFileFailure.CouldNotSave, completed.report.failed.single().reason)
    }
  }

  @Test
  fun writeSideStorageFullMidBatchReplaysEarlierItemsAndReportsRemainingAsStorageFull() = runTest {
    var insertCalls = 0
    val faults = Faults { point ->
      if (point == CharacterWritePoint.InsertRowWritten) {
        val call = ++insertCalls
        if (call == 2 || call >= 4) {
          throw IOException("No space left on device")
        }
      }
    }
    BulkImportHarness(
      Files.createTempDirectory(tempDir, "db-write-storage-full"),
      faults = faults,
      workerCount = 1,
      batchSize = 50,
    ).use { harness ->
      val folder = writeFolder(
        tempDir,
        "write-storage-full",
        mapOf(
          "01-mara.png" to ImporterCorpus.ccv3PngFile.bytes,
          "02-tamsin.charx" to ImporterCorpus.charx.bytes,
          "03-bram.json" to ImporterCorpus.ccv1Json.bytes,
        ),
      )

      val (outcome, fallbacks) = importRecordingFallbacks(harness, BulkImportSource.Folder(folder))

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      assertOneEntryPerFullStorage(fallbacks, times = 2)
      assertEquals(1, harness.characters.list().size)
      assertEquals(1, completed.report.imported.size)
      assertEquals(2, completed.report.failed.size)
      assertTrue(completed.report.failed.all { it.reason == BulkFileFailure.StorageFull })
    }
  }

  @Test
  fun transactionRollbackOnStorageFullMidBatchReplaysAllEarlierItemsIntoDatabaseAndReport() = runTest {
    var savedCalls = 0
    val faults = Faults { point ->
      if (point == BulkImportWritePoint.AfterItemSavedInBatch) {
        val call = ++savedCalls
        if (call == 3 || call >= 6) {
          throw IOException("SQLITE_FULL: database or disk is full")
        }
      }
    }
    BulkImportHarness(
      Files.createTempDirectory(tempDir, "db-tx-storage-full"),
      faults = faults,
      workerCount = 1,
      batchSize = 50,
    ).use { harness ->
      val folder = writeFolder(
        tempDir,
        "tx-storage-full",
        mapOf(
          "01-mara.png" to ImporterCorpus.ccv3PngFile.bytes,
          "02-tamsin.charx" to ImporterCorpus.charx.bytes,
          "03-bram.json" to ImporterCorpus.ccv1Json.bytes,
          "04-lore.json" to BulkTestFixtures.lorebookJson,
        ),
      )

      val (outcome, fallbacks) = importRecordingFallbacks(harness, BulkImportSource.Folder(folder))

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      assertOneEntryPerFullStorage(fallbacks, times = 2)
      val storedIds = harness.characters.list().map { it.id }.toSet()
      assertEquals(2, storedIds.size)
      assertEquals(storedIds, completed.report.imported.map { it.id }.toSet())
      assertEquals(
        listOf(
          "03-bram.json" to BulkFileFailure.StorageFull,
          "04-lore.json" to BulkFileFailure.StorageFull,
        ),
        completed.report.failed.map { it.path to it.reason },
      )
    }
  }

  @Test
  fun replayAfterStorageFullPreservesRegexZipSkippedEntryFailures() = runTest {
    var savedCalls = 0
    val faults = Faults { point ->
      if (point == BulkImportWritePoint.AfterItemSavedInBatch) {
        val call = ++savedCalls
        if (call == 2 || call >= 4) {
          throw IOException("No space left on device")
        }
      }
    }
    val nestedRegexZip = CardFixtures.zip(
      "a.json" to BulkTestFixtures.regexFirstJson,
      "b.json" to """{"foo":1}""".encodeToByteArray(),
    )
    BulkImportHarness(
      Files.createTempDirectory(tempDir, "db-replay-regex-skipped"),
      faults = faults,
      workerCount = 1,
      batchSize = 50,
    ).use { harness ->
      val folder = writeFolder(
        tempDir,
        "replay-regex-skipped",
        mapOf(
          "01-mara.png" to ImporterCorpus.ccv3PngFile.bytes,
          "02-rules.zip" to nestedRegexZip,
        ),
      )

      val outcome = harness.importer.import(
        BulkImportSource.Folder(folder),
        alwaysAnswer(AlreadyInLibraryChoice.Copy),
      )

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      assertEquals(1, harness.characters.list().size)
      assertEquals(emptyList(), harness.regexSets.all())
      assertEquals(1, completed.report.imported.size)
      assertEquals(
        listOf(
          BulkFailedFile("02-rules.zip/b.json", BulkItemKind.RegexSet, BulkFileFailure.NotSupported),
          BulkFailedFile("02-rules.zip", BulkItemKind.RegexSet, BulkFileFailure.StorageFull),
        ),
        completed.report.failed,
      )
    }
  }

  @Test
  fun unexpectedExceptionAfterCommittedBatchReturnsPartialReportWithCouldNotSave() = runTest {
    var batchSaves = 0
    val faults = Faults { point ->
      if (point == BulkImportWritePoint.AfterItemSavedInBatch && ++batchSaves == 2) {
        error("unexpected crash")
      }
    }
    BulkImportHarness(
      Files.createTempDirectory(tempDir, "db-unexpected"),
      faults = faults,
      workerCount = 1,
      batchSize = 1,
    ).use { harness ->
      val folder = writeFolder(
        tempDir,
        "unexpected-folder",
        mapOf(
          "01-mara.png" to ImporterCorpus.ccv3PngFile.bytes,
          "02-bram.json" to ImporterCorpus.ccv1Json.bytes,
          "03-lore.json" to BulkTestFixtures.lorebookJson,
        ),
      )

      val bulkImports = harness.bulkImports(scheduledTaskRunner(ControllableKeepAlive()))
      val job = assertNotNull(bulkImports.start(BulkImportSource.Folder(folder)))
      job.join()

      val finished = assertIs<ImportTaskState.Finished<BulkSourceKind, BulkImportReport, BulkImportProblem>>(
        bulkImports.state.value,
      )
      val failed = assertIs<ImportOutcome.Failed<BulkImportReport, BulkImportProblem>>(finished.outcome)
      assertEquals(BulkImportProblem.CouldNotSave, failed.problem)
      val partial = assertNotNull(failed.partialReport)
      assertEquals(1, partial.imported.size)
      assertEquals(1, harness.characters.list().size)
      assertEquals(2, partial.failed.size)
      assertTrue(partial.failed.all { it.reason == BulkFileFailure.CouldNotSave })
    }
  }

  @Test
  fun taskRunnerHandlesQuestionPauseAndBackgroundTimeOut() = runTest {
    BulkImportHarness(
      Files.createTempDirectory(tempDir, "db-runner"),
      workerCount = 1,
      batchSize = 1,
    ).use { harness ->
      harness.characters.importedCharacter(ImporterCorpus.ccv3PngFile)

      val folder = writeFolder(
        tempDir,
        "runner-folder",
        mapOf(
          "01-mara.png" to ImporterCorpus.ccv3PngFile.bytes,
          "02-bram.json" to ImporterCorpus.ccv1Json.bytes,
          "03-lore.json" to BulkTestFixtures.lorebookJson,
        ),
      )

      val keepAlive = ControllableKeepAlive()
      val bulkImports = harness.bulkImports(scheduledTaskRunner(keepAlive))
      val job = assertNotNull(bulkImports.start(BulkImportSource.Folder(folder)))
      val waiting = bulkImports.state.first { state ->
        state is ImportTaskState.Running && state.question != null
      } as ImportTaskState.Running
      assertEquals("01-mara.png", waiting.question?.fileName)

      assertNotNull(keepAlive.losses).backgroundTimeRanOut()
      job.join()

      val finished = assertIs<ImportTaskState.Finished<BulkSourceKind, BulkImportReport, BulkImportProblem>>(
        bulkImports.state.value,
      )
      val cut = assertIs<ImportOutcome.Cut<BulkImportReport>>(finished.outcome)
      assertTrue(cut.report.failed.isNotEmpty())
      assertTrue(cut.report.failed.all { it.reason == BulkFileFailure.BackgroundTimeRanOut })
    }
  }

  @Test
  fun taskRunnerCompletesAndQueuesPresetSamplerOffers() = runTest {
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-offers")).use { harness ->
      val folder = writeFolder(
        tempDir,
        "offers-folder",
        mapOf(
          "compass.json" to BulkTestFixtures.presetWithSamplersAndProxyJson,
          "mara.png" to ImporterCorpus.ccv3PngFile.bytes,
        ),
      )

      val bulkImports = harness.bulkImports(scheduledTaskRunner(ControllableKeepAlive()))
      val job = assertNotNull(bulkImports.start(BulkImportSource.Folder(folder)))
      job.join()

      val finished = assertIs<ImportTaskState.Finished<BulkSourceKind, BulkImportReport, BulkImportProblem>>(
        bulkImports.state.value,
      )
      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(finished.outcome)
      assertEquals(2, completed.report.imported.size)
      assertEquals(1, completed.report.samplerOffers.size)
      val offer = completed.report.samplerOffers.single()
      assertEquals("compass", offer.presetName)
      assertEquals(0.85, offer.samplers.onConnection.temperature)

      bulkImports.dismiss()
      assertEquals(ImportTaskState.Idle, bulkImports.state.value)
    }
  }

  @Test
  fun taskRunnerAnswersDuplicateQuestionAndContinues() = runTest {
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-answer"), workerCount = 1).use { harness ->
      harness.characters.importedCharacter(ImporterCorpus.ccv3PngFile)
      val folder = writeFolder(
        tempDir,
        "dup-folder",
        mapOf(
          "mara.png" to ImporterCorpus.ccv3PngFile.bytes,
          "lore.json" to BulkTestFixtures.lorebookJson,
        ),
      )

      val bulkImports = harness.bulkImports(scheduledTaskRunner(ControllableKeepAlive()))
      val job = assertNotNull(bulkImports.start(BulkImportSource.Folder(folder)))
      bulkImports.state.first { it is ImportTaskState.Running && it.question != null }
      bulkImports.answer(AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy, forTheRestOfThePick = false))
      job.join()

      val finished = assertIs<ImportTaskState.Finished<BulkSourceKind, BulkImportReport, BulkImportProblem>>(
        bulkImports.state.value,
      )
      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(finished.outcome)
      assertEquals(2, harness.characters.list().size)
      assertEquals(1, harness.lorebooks.lorebooks().first().size)
      assertEquals(2, completed.report.imported.size)
      assertEquals(emptyList(), completed.report.failed)
    }
  }

  private suspend fun importRecordingFallbacks(harness: BulkImportHarness, source: BulkImportSource) =
    RecordedFallbacks().use { fallbacks ->
      val outcome = harness.importer.import(source, alwaysAnswer(AlreadyInLibraryChoice.Copy))
      outcome to fallbacks.entries
    }

  private fun assertOneEntryPerFullStorage(fallbacks: List<String>, times: Int) {
    assertEquals(times, fallbacks.size)
    fallbacks.forEach { assertContains(it, "java.io.IOException\n") }
  }

  private fun mixedCorpusFiles():Map<String, ByteArray> = mapOf(
    "characters/mara.png" to ImporterCorpus.ccv3PngFile.bytes,
    "characters/bram.json" to ImporterCorpus.ccv1Json.bytes,
    "characters/tamsin.charx" to ImporterCorpus.charx.bytes,
    "lorebooks/saltmarsh.json" to BulkTestFixtures.lorebookJson,
    "presets/compass.json" to BulkTestFixtures.presetWithSamplersAndProxyJson,
    "regex/01-whispers.json" to BulkTestFixtures.regexFirstJson,
    "regex/02-ellipses.json" to BulkTestFixtures.regexSecondJson,
    "regex/bundled-scripts.zip" to BulkTestFixtures.regexZipBytes,
    "tavo/other-theme.json" to BulkTestFixtures.tavoThemeJson,
    "bad/broken.png" to ImporterCorpus.brokenPng.bytes,
    "bad/broken.json" to "{not valid json".encodeToByteArray(),
    "bad/readme.txt" to "plain text".encodeToByteArray(),
    "bad/escape.charx" to ImporterCorpus.charxEscape.bytes,
  )

  private suspend fun assertMixedCorpusResult(
    report: BulkImportReport,
    expectedLooseSetName: String,
    harness: BulkImportHarness,
  ) {
    assertEquals(3, harness.characters.list().size)
    assertEquals(2, harness.lorebooks.lorebooks().first().size)
    assertEquals(1, harness.presets.presets().first().size)

    val regexSets = harness.regexSets.all().associateBy { it.name }
    assertEquals(setOf(expectedLooseSetName, "bundled-scripts"), regexSets.keys)
    assertEquals(
      listOf("Strip stage whispers", "Normalize ellipses"),
      regexSets.getValue(expectedLooseSetName).scripts.map { it.scriptName },
    )
    assertEquals(2, regexSets.getValue("bundled-scripts").scripts.size)

    val presetItem = report.imported.single { it.kind == BulkItemKind.Preset }
    assertEquals(BulkImportedDetail.Preset(credentialsSkipped = true, hasSamplers = true), presetItem.detail)
    assertEquals(1, report.samplerOffers.size)

    val skipped = report.skipped.single()
    assertEquals(BulkItemKind.Theme, skipped.kind)
    assertEquals(BulkSkipReason.UnsupportedKind, skipped.reason)

    val failuresByPath = report.failed.associate { it.path to it.reason }
    assertEquals(BulkFileFailure.Damaged(DamagedAs.Png), failuresByPath["bad/broken.png"])
    assertEquals(BulkFileFailure.Damaged(DamagedAs.Json), failuresByPath["bad/broken.json"])
    assertEquals(BulkFileFailure.NotSupported, failuresByPath["bad/readme.txt"])
    assertEquals(BulkFileFailure.Unsafe, failuresByPath["bad/escape.charx"])
  }
}
