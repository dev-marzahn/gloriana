package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportHarness
import dev.marzahn.gloriana.logic.bulkimport.BulkImportReport
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.alwaysAnswer
import dev.marzahn.gloriana.logic.bulkimport.path
import dev.marzahn.gloriana.logic.bulkimport.writeFolder
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SillyTavernFileFailuresTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun damagedAndUnsupportedSettingsLorebooksAndPresetsAreNamedWithTheirReason() = runTest {
    val damagedJson = "{ cut off".encodeToByteArray()
    val unrelatedJson = """{"unrelated": true}""".encodeToByteArray()
    val dataFolder = writeFolder(
      directory,
      "data",
      mapOf(
        "settings.json" to damagedJson,
        "worlds/Damaged.json" to damagedJson,
        "worlds/Unrelated.json" to unrelatedJson,
        "OpenAI Settings/Damaged.json" to damagedJson,
        "OpenAI Settings/Unrelated.json" to unrelatedJson,
      ),
    )

    BulkImportHarness(directory.resolve("library")).use { harness ->
      val outcome = harness.importer.import(
        BulkImportSource.SillyTavernDataFolder(dataFolder),
        alwaysAnswer(AlreadyInLibraryChoice.Copy),
      )

      val report = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome).report
      val damaged = BulkFileFailure.Damaged(DamagedAs.Json)
      assertEquals(
        setOf(
          Triple("settings.json", BulkItemKind.Settings, damaged),
          Triple("worlds/Damaged.json", BulkItemKind.Lorebook, damaged),
          Triple("worlds/Unrelated.json", BulkItemKind.Lorebook, BulkFileFailure.NotSupported),
          Triple("OpenAI Settings/Damaged.json", BulkItemKind.Preset, damaged),
          Triple("OpenAI Settings/Unrelated.json", BulkItemKind.Preset, BulkFileFailure.NotSupported),
        ),
        report.failed.map { Triple(it.path, it.kind, it.reason) }.toSet(),
      )
      assertEquals(emptyList(), report.imported)
    }
  }
}
