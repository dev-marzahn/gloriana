package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.fixtures.ImportSearchFixtures
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class BulkImportTavoExportsTest {
  @TempDir
  lateinit var tempDir: Path

  @Test
  fun tavoExportFixtureImportsCharactersLorebooksPresetsAndRegexAndSkipsOther() = runTest {
    val manifest = ImportSearchFixtures.tavoExportsManifest()
    val files = manifest.files.associate { entry ->
      entry.file to Files.readAllBytes(ImportSearchFixtures.tavoExportsDir.resolve(entry.file))
    }

    BulkImportHarness(Files.createTempDirectory(tempDir, "db-tavo-folder")).use { harness ->
      val folder = writeFolder(tempDir, "tavo-exports", files)
      val outcome = harness.importer.import(
        BulkImportSource.Folder(folder),
        alwaysAnswer(AlreadyInLibraryChoice.Copy),
      )

      val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
      assertEquals(emptyList(), completed.report.failed)
      assertEquals(manifest.counts.characters, harness.characters.list().size)
      assertEquals(manifest.counts.lorebooks, harness.lorebooks.lorebooks().first().size)
      assertEquals(manifest.counts.presets, harness.presets.presets().first().size)
      assertEquals(manifest.counts.regexSets, harness.regexSets.all().size)
      assertEquals(manifest.counts.skipped, completed.report.skipped.size)

      assertEquals(
        manifest.files.single { it.kind == "character" }.name,
        harness.characters.list().single().name,
      )
      assertEquals(
        manifest.files.single { it.kind == "lorebook" }.name,
        harness.lorebooks.lorebooks().first().single().name,
      )
      assertEquals(
        manifest.files.single { it.kind == "preset" }.name,
        harness.presets.presets().first().single().name,
      )
      assertEquals(
        listOf(manifest.files.single { it.kind == "regex" }.name),
        harness.regexSets.all().single().scripts.map { it.scriptName },
      )
      assertEquals(
        BulkSkipReason.UnsupportedKind,
        completed.report.skipped.single().reason,
      )
    }
  }
}
