package dev.marzahn.gloriana.logic.summary

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.storage.MigrationHarness
import dev.marzahn.gloriana.logic.summary.storage.StaleMark
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class StoreSnippetStaleMarkMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aVersionFourteenStaleSnippetIsMarkedChangedAtItsLastUpdateAndAFreshOneHasNoMark() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 14, ::storeTwoSnippets)

    val marks = harness.migrateToLatest { database ->
      listOf(STALE, FRESH).associateWith { hex -> database.snippetDao().find(id(hex))?.staleMark }
    }

    assertEquals(mapOf(STALE to StaleMark(StaleCause.Changed, markedAt = 10), FRESH to null), marks)
  }

  private fun storeTwoSnippets(connection: SQLiteConnection) {
    connection.execSQL(
      "INSERT INTO snippets (id, chatId, layer, position, text, stale, edited, firstPosition, lastPosition, " +
        "coveredBy, updatedAt) VALUES " +
        "(x'$STALE', x'$CHAT', 0, 0, 'Ada greeted Wren.', 1, 0, 0, 1, NULL, 10), " +
        "(x'$FRESH', x'$CHAT', 0, 1, 'Wren answered.', 0, 0, 2, 3, NULL, 11)",
    )
  }

  private companion object {
    const val CHAT = "0192f6a0d4c37a1b8c2d3e4f5a6b7c03"
    const val STALE = "0192f6a0d4c37a1b8c2d3e4f5a6b7f01"
    const val FRESH = "0192f6a0d4c37a1b8c2d3e4f5a6b7f02"

    fun id(hex: String) = Uuid.parseHex(hex)
  }
}
