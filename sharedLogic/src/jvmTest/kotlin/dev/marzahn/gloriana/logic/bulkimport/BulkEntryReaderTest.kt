package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.CardFileRead
import dev.marzahn.gloriana.logic.characters.CardReader
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.ImporterCorpus
import dev.marzahn.gloriana.logic.characters.files.JvmCardReader
import dev.marzahn.gloriana.logic.files.InMemoryPickedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.presets.file.PresetJsonReader
import dev.marzahn.gloriana.logic.regexscripts.import.JvmRegexZipReader
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val HUNG_AFTER_SECONDS = 10L

class BulkEntryReaderTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aCardWhoseReadOutlastsAStopLeavesNoStagedFiles() = runTest {
    CharacterLibrary(directory).use { library ->
      val cards = CardReaderHeldAfterReading(JvmCardReader(library.assets, ProblemLog { _, _ -> }))
      val reader = BulkEntryReader(
        BulkFileClassifier(cards, JvmRegexZipReader(), PresetJsonReader(UuidV7IdFactory), UuidV7IdFactory),
        workerCount = 2,
      )
      val card = InMemoryPickedFile("mara.png", ImporterCorpus.ccv3PngFile.bytes)

      reader.readEach(
        listOf(BulkSourceEntry("huge.json", card, oversizedEntry = true), BulkSourceEntry("mara.png", card)),
      ) {
        cards.cardRead.await()
        assertTrue(library.stagingFiles().isNotEmpty())
        this@runTest.launch { cards.release() }
        NextRead.Stop
      }

      assertEquals(emptyList(), library.stagingFiles())
    }
  }
}

private class CardReaderHeldAfterReading(private val cards: CardReader) : CardReader by cards {
  val cardRead = CompletableDeferred<Unit>()
  private val released = CountDownLatch(1)

  override fun read(file: PickedFile): CardFileRead = cards.read(file).also {
    cardRead.complete(Unit)
    check(released.await(HUNG_AFTER_SECONDS, TimeUnit.SECONDS))
  }

  fun release() = released.countDown()
}
