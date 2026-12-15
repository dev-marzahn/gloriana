package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.characters.ImporterCorpus
import dev.marzahn.gloriana.logic.debug.FaultInjected
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class BulkImportFaultPointTest {
  @TempDir
  lateinit var tempDir: Path

  @TestFactory
  fun characterFaultPointsDuringBulkImportLeaveNoHalfItem() = listOf(
    CharacterWritePoint.InsertRowWritten,
    CharacterWritePoint.UpdateChildrenRemoved,
    CharacterWritePoint.UpdateRowWritten,
  ).map { point ->
    DynamicTest.dynamicTest(point.name) {
      var armed = false
      val faults = Faults { reached -> if (armed && reached == point) throw FaultInjected(reached) }
      BulkImportHarness(
        Files.createTempDirectory(tempDir, "fault-${point.name}"),
        faults = faults,
        workerCount = 1,
      ).use { harness ->
        runTest {
          val existing = harness.characters.importedCharacter(ImporterCorpus.charx)
          val before = harness.characters.list() to harness.database.tombstoneDao().all()
          armed = true

          val file = when (point) {
            CharacterWritePoint.InsertRowWritten -> "new.json" to ImporterCorpus.ccv1Json.bytes
            else -> "updated.charx" to ImporterCorpus.charxUpdated.bytes
          }
          val folder = writeFolder(tempDir, "folder-${point.name}", mapOf(file))
          val outcome = harness.importer.import(
            BulkImportSource.Folder(folder),
            alwaysAnswer(AlreadyInLibraryChoice.Update),
          )

          val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
          assertEquals(1, completed.report.failed.size)
          assertEquals(BulkFileFailure.CouldNotSave, completed.report.failed.single().reason)
          assertEquals(before, harness.characters.list() to harness.database.tombstoneDao().all())
          assertEquals(existing, harness.characters.character(existing.id))
        }
      }
    }
  }

  @Test
  fun batchCrashBeforeCommitRollsBackWholeUncommittedBatchLeavingNoHalfItem() = runTest {
    var savedInBatch = 0
    val faults = Faults { reached ->
      if (reached == BulkImportWritePoint.AfterItemSavedInBatch && ++savedInBatch == 2) {
        throw FaultInjected(reached)
      }
    }
    BulkImportHarness(
      Files.createTempDirectory(tempDir, "fault-batch"),
      faults = faults,
      workerCount = 1,
      batchSize = 50,
    ).use { harness ->
      val folder = writeFolder(
        tempDir,
        "batch-crash",
        mapOf(
          "01-mara.png" to ImporterCorpus.ccv3PngFile.bytes,
          "02-tamsin.charx" to ImporterCorpus.charx.bytes,
          "03-lore.json" to BulkTestFixtures.lorebookJson,
        ),
      )

      assertFailsWith<FaultInjected> {
        harness.importer.import(
          BulkImportSource.Folder(folder),
          alwaysAnswer(AlreadyInLibraryChoice.Copy),
        )
      }

      assertEquals(emptyList(), harness.characters.list())
      assertEquals(emptyList(), harness.lorebooks.lorebooks().first())
    }
  }
}
