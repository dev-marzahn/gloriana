package dev.marzahn.gloriana.android.bulkimport

import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.android.di.androidAppModule
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.bulkimport.BulkImportReport
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.BulkImporter
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.AndroidPickedFile
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.androidGlorianaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val TAG = "BulkImportTiming"
private const val EXPECTED_CARDS = 500
private const val TIMING_RUNS = 5
private const val LOW_END_BUDGET_MS = 90_000L
private const val MIN_CORPUS_BYTES = 250_000_000L
private const val CORPUS_PATH = "/data/local/tmp/bulk-500-characters.zip"

class BulkImportDeviceTimingTest {
  private val context = InstrumentationRegistry.getInstrumentation().targetContext

  @Test
  fun zipOf500ImportsWithinLowEndPhoneBudget() = runBlocking {
    val zipFile = File(CORPUS_PATH)
    assumeTrue(
      "Missing corpus zip at $CORPUS_PATH; push the generated 500 PNG Character Card zip before running this test.",
      zipFile.isFile && zipFile.canRead(),
    )
    assertTrue(
      zipFile.length() >= MIN_CORPUS_BYTES,
      "Expected ~300 MB PNG corpus zip at $CORPUS_PATH, found ${zipFile.length()} bytes.",
    )
    val timingsMs = mutableListOf<Long>()
    repeat(TIMING_RUNS) { runIndex ->
      val runDir = File(context.cacheDir, "bulk-500-timing-$runIndex").apply {
        deleteRecursively()
        mkdirs()
      }
      val koin = koinApplication {
        allowOverride(true)
        androidContext(context)
        modules(
          androidAppModule,
          module {
            single<LibraryDirectory> { LibraryDirectory { runDir.toPath() } }
            single { androidGlorianaDatabase(androidContext(), runDir.toPath()) }
          },
        )
      }
      try {
        val importer = koin.koin.get<BulkImporter>()
        val characters = koin.koin.get<CharacterRepository>()
        assertEquals(0, characters.characters().first().size)
        val startNanos = System.nanoTime()
        val outcome = importer.import(
          BulkImportSource.Zip(AndroidPickedFile(context.contentResolver, Uri.fromFile(zipFile))),
          AlreadyInLibraryQuestion { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy, forTheRestOfThePick = true) },
        )
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
        timingsMs += elapsedMs

        val completed = assertIs<ImportOutcome.Completed<BulkImportReport>>(outcome)
        assertEquals(emptyList(), completed.report.failed)
        assertEquals(EXPECTED_CARDS, completed.report.imported.size)
        assertEquals(EXPECTED_CARDS, characters.characters().first().size)
      } finally {
        fallingBackTo(Unit) { koin.koin.get<GlorianaDatabase>().close() }
        koin.close()
        runDir.deleteRecursively()
      }
    }
    val sorted = timingsMs.sorted()
    val medianMs = sorted[sorted.size / 2]
    Log.i(TAG, "BULK_500_ANDROID_TIMINGS_MS=$timingsMs medianMs=$medianMs bytes=${zipFile.length()}")
    assertTrue(medianMs < LOW_END_BUDGET_MS, "Android bulk 500 median ${medianMs}ms exceeded ${LOW_END_BUDGET_MS}ms")
  }
}
