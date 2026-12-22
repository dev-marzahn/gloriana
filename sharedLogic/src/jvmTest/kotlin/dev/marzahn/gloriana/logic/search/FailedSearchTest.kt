package dev.marzahn.gloriana.logic.search

import androidx.paging.testing.ErrorRecovery
import androidx.paging.testing.asSnapshot
import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class FailedSearchTest {
  @TempDir
  lateinit var tempDir: Path

  @Test
  fun `a search that can't read its table shows the failure, logs it once and finds the rows on retry`() = runTest {
    LorebookLibrary(tempDir.resolve("failed-search")).use { library ->
      library.created(Lorebook(UuidV7IdFactory.newId(), "Harbour", global = false, entries = emptyList()))
      val search = LibrarySearch(library.database, library.database.searchDao())
      suspend fun rename(from: String, to: String) =
        library.database.useWriterConnection { it.execSQL("ALTER TABLE $from RENAME TO $to") }
      rename("lorebooks", "lorebooks_away")

      RecordedFallbacks().use { fallbacks ->
        var failures = 0
        val found = search.lorebooks(LorebookSearchQuery(text = "Harbour")).asSnapshot(
          onError = {
            failures++
            runBlocking { rename("lorebooks_away", "lorebooks") }
            ErrorRecovery.RETRY
          },
        )

        assertEquals(listOf("Harbour"), found.map { it.name })
        assertEquals(1, failures)
        assertContains(fallbacks.entries.single(), "SQLiteException")
      }
    }
  }
}
