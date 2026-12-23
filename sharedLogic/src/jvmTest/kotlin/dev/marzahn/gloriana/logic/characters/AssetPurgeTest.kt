package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetPurge
import dev.marzahn.gloriana.logic.assets.AssetSwitch
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.assets.PurgeOutcome
import dev.marzahn.gloriana.logic.assets.PurgeRule
import dev.marzahn.gloriana.logic.assets.purgeRuleAtStart
import dev.marzahn.gloriana.logic.characters.storage.CharacterAssetReferences
import dev.marzahn.gloriana.logic.debug.DebugSignal
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

class AssetPurgeTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var library: CharacterLibrary
  private lateinit var purge: AssetPurge

  @BeforeEach
  fun open() {
    library = CharacterLibrary(directory)
    purge = AssetPurge(
      store = library.assets,
      library = LibraryDirectory { directory },
      references = listOf(CharacterAssetReferences(library.database.characterDao())),
      lock = library.lock,
      clock = library.updatedAt,
    )
  }

  @AfterEach
  fun close() = library.close()

  @Test
  fun runningNowRemovesOnlyFilesNoCharacterUses() = runTest {
    val tamsin = library.importedCharacter(ImporterCorpus.charx)
    val kept = library.importedCharacter(ImporterCorpus.ccv3PngFile)
    library.deletes.delete(tamsin.id, ChatsOfDeletedCharacter.Keep)

    val removed = purge.run(PurgeRule.Now)

    assertEquals(PurgeOutcome.Completed(3), removed)
    val storedHashes = library.storedFiles()
    assertTrue(checkNotNull(kept.avatar).hex in storedHashes)
    assertFalse(checkNotNull(tamsin.avatar).hex in storedHashes)
  }

  @Test
  fun thePurgeNowSwitchRunsTheStartPurgeNowWhetherOrNotOneIsDue() {
    assertEquals(PurgeRule.Now, purgeRuleAtStart(switches(purgeNow = true)) { false })
  }

  @Test
  fun withoutTheSwitchTheStartPurgeRunsOnScheduleOnlyWhenDue() {
    assertEquals(PurgeRule.Scheduled, purgeRuleAtStart(switches(purgeNow = false)) { true })
    assertNull(purgeRuleAtStart(switches(purgeNow = false)) { false })
  }

  private fun switches(purgeNow: Boolean) = object : DebugSwitches {
    override fun isOn(switch: DebugSwitch) = purgeNow && switch == AssetSwitch.PurgeNow

    override fun take(signal: DebugSignal) = false
  }

  @Test
  fun theScheduledPurgeKeepsFilesYoungerThanADay() = runTest {
    val tamsin = library.importedCharacter(ImporterCorpus.charx)
    library.deletes.delete(tamsin.id, ChatsOfDeletedCharacter.Keep)
    library.clock.epochMillis = System.currentTimeMillis()

    assertEquals(PurgeOutcome.Completed(0), purge.run(PurgeRule.Scheduled))
    assertTrue(checkNotNull(tamsin.avatar).hex in library.storedFiles())
  }

  @Test
  fun theScheduledPurgeRemovesUnusedFilesOlderThanADay() = runTest {
    val tamsin = library.importedCharacter(ImporterCorpus.charx)
    val kept = library.importedCharacter(ImporterCorpus.ccv3PngFile)
    library.deletes.delete(tamsin.id, ChatsOfDeletedCharacter.Keep)
    val twoDaysAgo = System.currentTimeMillis() - 2.days.inWholeMilliseconds
    val deletedAvatar = checkNotNull(tamsin.avatar)
    Files.setLastModifiedTime(Path.of(library.assets.pathOf(deletedAvatar)), FileTime.fromMillis(twoDaysAgo))
    library.clock.epochMillis = System.currentTimeMillis()

    assertEquals(PurgeOutcome.Completed(1), purge.run(PurgeRule.Scheduled))
    assertFalse(deletedAvatar.hex in library.storedFiles())
    assertTrue(checkNotNull(kept.avatar).hex in library.storedFiles())
  }

  @Test
  fun theScheduledPurgeCleansOldStagingFilesAndIgnoresDirectories() = runTest {
    val staging = directory.resolve("assets").resolve("staging")
    Files.createDirectories(staging)
    val oldStaging = staging.resolve("old.tmp").also { Files.writeString(it, "old") }
    val youngStaging = staging.resolve("young.tmp").also { Files.writeString(it, "young") }
    val strayDir = Files.createDirectories(staging.resolve("stray-dir"))
    Files.writeString(strayDir.resolve("nested.tmp"), "nested")
    val twoDaysAgo = System.currentTimeMillis() - 2.days.inWholeMilliseconds
    Files.setLastModifiedTime(oldStaging, FileTime.fromMillis(twoDaysAgo))
    library.clock.epochMillis = System.currentTimeMillis()

    assertEquals(PurgeOutcome.Completed(0), purge.run(PurgeRule.Scheduled))
    assertFalse(Files.exists(oldStaging))
    assertTrue(Files.exists(youngStaging))
    assertTrue(Files.isDirectory(strayDir))
  }

  @Test
  fun runningNowKeepsYoungStagingFilesAndRemovesOldOnes() = runTest {
    val staging = directory.resolve("assets").resolve("staging")
    Files.createDirectories(staging)
    val oldStaging = staging.resolve("old.tmp").also { Files.writeString(it, "old") }
    val youngStaging = staging.resolve("young.tmp").also { Files.writeString(it, "young") }
    val twoDaysAgo = System.currentTimeMillis() - 2.days.inWholeMilliseconds
    Files.setLastModifiedTime(oldStaging, FileTime.fromMillis(twoDaysAgo))
    library.clock.epochMillis = System.currentTimeMillis()

    assertEquals(PurgeOutcome.Completed(0), purge.run(PurgeRule.Now))
    assertFalse(Files.exists(oldStaging))
    assertTrue(Files.exists(youngStaging))
  }

  @Test
  fun anOldUnusedFilePickedAgainAsAnAvatarIsKeptByTheScheduledPurge() = runTest {
    val image = CardFixtures.image(90)
    val avatar = CorpusFile("avatar.png", image)
    val picked = assertIs<AvatarPick.Picked>(library.saves.pickAvatar(avatar)).avatar
    val twoDaysAgo = System.currentTimeMillis() - 2.days.inWholeMilliseconds
    Files.setLastModifiedTime(Path.of(library.assets.pathOf(picked)), FileTime.fromMillis(twoDaysAgo))

    library.saves.pickAvatar(avatar)
    library.clock.epochMillis = System.currentTimeMillis()

    assertEquals(PurgeOutcome.Completed(0), purge.run(PurgeRule.Scheduled))
    assertEquals(listOf(picked.hex), library.storedFiles().toList())
    assertContentEquals(image, Files.readAllBytes(Path.of(library.assets.pathOf(picked))))
  }

  @Test
  fun thePurgeWaitsForNoImport() = runTest {
    val asked = CompletableDeferred<Unit>()
    library.importedCharacter(ImporterCorpus.charx)
    val pick = async {
      library.repository.import(listOf(ImporterCorpus.charx), {
        asked.complete(Unit)
        awaitCancellation()
      })
    }
    asked.await()

    assertEquals(PurgeOutcome.SkippedImportInProgress, purge.run(PurgeRule.Now))
    pick.cancelAndJoin()
  }

  @Test
  fun aKeptPreMigrationCopyStopsThePurge() = runTest {
    val tamsin = library.importedCharacter(ImporterCorpus.charx)
    library.deletes.delete(tamsin.id, ChatsOfDeletedCharacter.Keep)
    Files.createDirectories(directory.resolve("pre-migration"))

    assertEquals(PurgeOutcome.SkippedKeptBackup, purge.run(PurgeRule.Now))
  }

  @Test
  fun aPurgeIsDueOnceADayHasPassed() = runTest {
    assertTrue(purge.isDue())
    purge.run(PurgeRule.Scheduled)

    assertFalse(purge.isDue())
  }

  @Test
  fun aPurgeIsDueAndTheFailureRecordedWhenTheLastRunCantBeRead() {
    RecordedFallbacks().use { fallbacks ->
      assertTrue(purge.isDue())
      assertEquals(emptyList(), fallbacks.entries)

      Files.createDirectories(directory.resolve("last-purge"))
      assertTrue(purge.isDue())
      assertContains(fallbacks.entries.single(), "java.io.IOException")
    }
  }
}
