package dev.marzahn.gloriana.logic.storage

import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScriptTarget
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexTargetConsent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class AddRegexTargetConsentMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aVersionSixteenLibraryMigratesAndStoresRegexTargetConsent() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 16) {}
    val characterTarget = RegexScriptTarget.Character(Uuid.random())
    val presetTarget = RegexScriptTarget.Preset(Uuid.random())

    harness.migrateToLatest { database ->
      val clock = UpdatedAtClock(TestClock(epochMillis = 5_000))
      val consent = RegexTargetConsent(database, database.regexScriptDao(), clock)

      assertFalse(consent.isAllowed(characterTarget))
      assertFalse(consent.observeAllowed(presetTarget).first())

      consent.setAllowed(characterTarget, allowed = true)
      consent.setAllowed(presetTarget, allowed = true)
      assertTrue(consent.isAllowed(characterTarget))
      assertTrue(consent.observeAllowed(presetTarget).first())

      consent.setAllowed(characterTarget, allowed = false)
      assertFalse(consent.isAllowed(characterTarget))
    }
  }
}
