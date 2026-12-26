package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.settings.storage.LibrarySettingEntity
import dev.marzahn.gloriana.logic.storage.DATABASE_FILE_NAME
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppearancesTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aFreshInstallDefaultsToSystemDefault() = runBlocking {
    launched { appearances ->
      assertEquals(Appearance.SystemDefault, appearances.current())
      assertEquals(Appearance.SystemDefault, appearances.choice.first())
    }
  }

  @Test
  fun eachChoiceSurvivesARestart() = runBlocking {
    for (choice in Appearance.entries) {
      launched { appearances -> assertNull(appearances.choose(choice)) }
      launched { appearances ->
        assertEquals(choice, appearances.current())
        assertEquals(choice, appearances.choice.first())
      }
    }
  }

  @Test
  fun aDamagedLibraryReadsAsSystemDefault() = runBlocking {
    directory.resolve(DATABASE_FILE_NAME).writeText("not a database ".repeat(100))

    launched { appearances -> assertEquals(Appearance.SystemDefault, appearances.current()) }
  }

  @Test
  fun aStoredChoiceFromANewerBuildReadsAsSystemDefault() = runBlocking {
    withDatabase { database ->
      database.librarySettingDao().upsert(LibrarySettingEntity("appearance", "\"amoled\"", 1))
    }

    launched { appearances ->
      assertEquals(Appearance.SystemDefault, appearances.current())
      assertEquals(Appearance.SystemDefault, appearances.choice.first())
    }
  }

  @Test
  fun isDarkFollowsSystemOnlyForSystemDefault() {
    assertFalse(Appearance.SystemDefault.isDark(systemInDarkTheme = false))
    assertTrue(Appearance.SystemDefault.isDark(systemInDarkTheme = true))
    assertFalse(Appearance.Light.isDark(systemInDarkTheme = false))
    assertFalse(Appearance.Light.isDark(systemInDarkTheme = true))
    assertTrue(Appearance.Dark.isDark(systemInDarkTheme = false))
    assertTrue(Appearance.Dark.isDark(systemInDarkTheme = true))
  }

  private suspend fun withDatabase(use: suspend (GlorianaDatabase) -> Unit) {
    val database = guardedGlorianaDatabase(directory)
    try {
      use(database)
    } finally {
      database.close()
    }
  }

  private suspend fun launched(use: suspend (Appearances) -> Unit) {
    withDatabase { database ->
      use(Appearances(LibrarySettings(database, UpdatedAtClock(TestClock(epochMillis = 1_000)))))
    }
  }
}
