package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.ImporterCorpus
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class BulkImportDeduplicationTest {
  @TempDir
  lateinit var tempDir: Path

  @Test
  fun reimportingSameFolderSkipsUnchangedNonCharactersAndAsksForCharacters() = runTest {
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-dedup")).use { harness ->
      val folder = writeFolder(
        tempDir,
        "reimport-set",
        mapOf(
          "mara.png" to ImporterCorpus.ccv3PngFile.bytes,
          "lore.json" to BulkTestFixtures.lorebookJson,
          "compass.json" to BulkTestFixtures.presetWithSamplersAndProxyJson,
          "r1.json" to BulkTestFixtures.regexFirstJson,
          "r2.json" to BulkTestFixtures.regexSecondJson,
        ),
      )

      val first = assertIs<ImportOutcome.Completed<BulkImportReport>>(
        harness.importer.import(BulkImportSource.Folder(folder), alwaysAnswer(AlreadyInLibraryChoice.Copy)),
      )
      assertEquals(4, first.report.imported.size)
      assertEquals(emptyList(), first.report.skipped)

      var questionsAsked = 0
      val second = assertIs<ImportOutcome.Completed<BulkImportReport>>(
        harness.importer.import(
          BulkImportSource.Folder(folder),
          AlreadyInLibraryQuestion {
            questionsAsked++
            AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel, forTheRestOfThePick = true)
          },
        ),
      )

      assertEquals(1, questionsAsked)
      assertEquals(emptyList(), second.report.imported)
      assertEquals(emptyList(), second.report.samplerOffers)
      val skippedByKind = second.report.skipped.associate { it.kind to it.reason }
      assertEquals(BulkSkipReason.DuplicateLeftOut, skippedByKind[BulkItemKind.Character])
      assertEquals(BulkSkipReason.AlreadyInLibrary, skippedByKind[BulkItemKind.Lorebook])
      assertEquals(BulkSkipReason.AlreadyInLibrary, skippedByKind[BulkItemKind.Preset])
      assertEquals(BulkSkipReason.AlreadyInLibrary, skippedByKind[BulkItemKind.RegexSet])
      val skippedRegex = second.report.skipped.single { it.kind == BulkItemKind.RegexSet }
      assertEquals("reimport-set (r1.json, r2.json)", skippedRegex.name)

      assertEquals(1, harness.characters.list().size)
      assertEquals(1, harness.lorebooks.lorebooks().first().size)
      assertEquals(1, harness.presets.presets().first().size)
      assertEquals(1, harness.regexSets.all().size)
    }
  }

  @Test
  fun nonCharactersWithChangedContentImportAsNewPerN1() = runTest {
    BulkImportHarness(Files.createTempDirectory(tempDir, "db-n1-diff")).use { harness ->
      val firstFolder = writeFolder(
        tempDir,
        "n1-set",
        mapOf(
          "lore.json" to BulkTestFixtures.lorebookJson,
          "compass.json" to BulkTestFixtures.presetWithSamplersAndProxyJson,
          "r1.json" to BulkTestFixtures.regexFirstJson,
          "r2.json" to BulkTestFixtures.regexSecondJson,
        ),
      )
      harness.importer.import(BulkImportSource.Folder(firstFolder), alwaysAnswer(AlreadyInLibraryChoice.Copy))

      val secondFolder = writeFolder(
        tempDir,
        "n1-set-v2",
        mapOf(
          "lore.json" to BulkTestFixtures.lorebookUpdatedJson,
          "compass.json" to BulkTestFixtures.presetModifiedJson,
          "r1.json" to BulkTestFixtures.regexSecondJson,
        ),
      )
      val second = assertIs<ImportOutcome.Completed<BulkImportReport>>(
        harness.importer.import(BulkImportSource.Folder(secondFolder), alwaysAnswer(AlreadyInLibraryChoice.Copy)),
      )

      assertEquals(3, second.report.imported.size)
      assertEquals(emptyList(), second.report.skipped)
      assertEquals(2, harness.lorebooks.lorebooks().first().size)
      assertEquals(2, harness.presets.presets().first().size)
      assertEquals(2, harness.regexSets.all().size)
    }
  }

  @Test
  fun matchingCharactersInSameBulkPickAskAndSupportUpdateAndForTheRest() = runTest {
    BulkImportHarness(
      Files.createTempDirectory(tempDir, "db-same-pick"),
      workerCount = 1,
      batchSize = 50,
    ).use { harness ->
      val folder = writeFolder(
        tempDir,
        "same-pick",
        mapOf(
          "01-tamsin.charx" to ImporterCorpus.charx.bytes,
          "02-tamsin-updated.charx" to ImporterCorpus.charxUpdated.bytes,
          "03-readme.txt" to "not a card".encodeToByteArray(),
        ),
      )

      val askedFilesLeft = mutableListOf<Int>()
      val outcome = assertIs<ImportOutcome.Completed<BulkImportReport>>(
        harness.importer.import(
          BulkImportSource.Folder(folder),
          AlreadyInLibraryQuestion { question ->
            askedFilesLeft += question.filesLeftAfterThis
            AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Update, forTheRestOfThePick = false)
          },
        ),
      )

      assertEquals(listOf(0), askedFilesLeft)
      assertEquals(1, harness.characters.list().size)
      val details = outcome.report.imported.map { it.detail }
      assertEquals(listOf(BulkImportedDetail.New, BulkImportedDetail.Updated), details)
    }
  }
}
