package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.settings.storage.LibrarySettingEntity
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class JavaScriptLevelsTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aFreshLibraryStartsWithJavaScriptOff() = runTest {
    withLevels { levels ->
      assertEquals(JavaScriptLevel.Off, levels.current())
      assertEquals(JavaScriptLevel.Off, levels.level.first())
    }
  }

  @Test
  fun eachChosenLevelReadsBackAfterReopen() = runTest {
    for (chosen in JavaScriptLevel.entries) {
      withLevels { levels -> assertNull(levels.choose(chosen)) }
      withLevels { levels ->
        assertEquals(chosen, levels.current())
        assertEquals(chosen, levels.level.first())
      }
    }
  }

  @Test
  fun anUnknownStoredLevelReadsAsOff() = runTest {
    withDatabase { database ->
      database.librarySettingDao().upsert(LibrarySettingEntity("javaScriptLevel", "\"future_mode\"", 1))
    }

    withLevels { levels ->
      assertEquals(JavaScriptLevel.Off, levels.current())
      assertEquals(JavaScriptLevel.Off, levels.level.first())
    }
  }

  private suspend fun withLevels(use: suspend (JavaScriptLevels) -> Unit) {
    withDatabase { database ->
      val settings = LibrarySettings(database, UpdatedAtClock(TestClock(epochMillis = 1_000)))
      use(JavaScriptLevels(settings))
    }
  }

  private suspend fun withDatabase(use: suspend (GlorianaDatabase) -> Unit) {
    val database = guardedGlorianaDatabase(directory)
    try {
      use(database)
    } finally {
      database.close()
    }
  }
}
