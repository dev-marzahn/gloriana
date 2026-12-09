package dev.marzahn.gloriana.logic.storage

import androidx.room.useReaderConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class ReplaceRegexScriptsWithSetsMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aVersionSeventeenLibraryDropsOldRegexTablesAndStoresRegexSets() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 17, ::seedOldRegexTables)
    val chatId = Uuid.parseHex(CHAT)
    val set = RegexSet(
      id = UuidV7IdFactory.newId(),
      name = "Formatting",
      scripts = listOf(
        RegexScript(
          id = UuidV7IdFactory.newId(),
          scriptName = "Bold",
          findRegex = "/\\*(.*?)\\*/g",
          replaceString = "<b>$1</b>",
          placement = listOf(2),
          markdownOnly = true,
        ),
      ),
    )

    harness.migrateToLatest { database ->
      val remainingOldTables = database.useReaderConnection { connection ->
        connection.usePrepared(
          "SELECT name FROM sqlite_master WHERE type = 'table' " +
            "AND name IN ('regex_scripts', 'regex_script_links', 'regex_target_consent')",
        ) { statement ->
          buildList {
            while (statement.step()) add(statement.getText(0))
          }
        }
      }
      assertEquals(emptyList(), remainingOldTables)

      val clock = UpdatedAtClock(TestClock(epochMillis = 5_000))
      val repo = RegexSetRepository(
        database,
        database.regexSetDao(),
        ChatLookup(database.chatDao()),
        clock,
        Tombstones(database, clock),
      )

      assertEquals(emptyList(), repo.all())
      repo.save(set)
      assertTrue(repo.attachToChat(chatId, set.id))
      assertEquals(listOf(set), repo.all())
      assertEquals(listOf(set), repo.observeForChat(chatId).first())
    }
  }

  private fun seedOldRegexTables(connection: SQLiteConnection) {
    connection.execSQL(
      "INSERT INTO chats (id, title, personaId, presetId, connectionId, updatedAt) " +
        "VALUES (x'$CHAT', 'Chat', x'$OLD_TARGET', x'$OLD_TARGET', NULL, 9)",
    )
    connection.execSQL(
      "INSERT INTO regex_scripts (id, sourceId, scriptName, findRegex, replaceString, trimStrings, placement, " +
        "disabled, markdownOnly, promptOnly, runOnEdit, substituteRegex, minDepth, maxDepth, scopes, extra, " +
        "position, updatedAt) VALUES (x'$OLD_SCRIPT', NULL, 'Old', '/a/g', 'b', '[]', '[2]', 0, 1, 0, 0, 0, " +
        "NULL, NULL, '[\"character\"]', '{}', 0, 10)",
    )
    connection.execSQL(
      "INSERT INTO regex_script_links (scriptId, targetKind, targetId, updatedAt) " +
        "VALUES (x'$OLD_SCRIPT', 'character', x'$OLD_TARGET', 11)",
    )
    connection.execSQL(
      "INSERT INTO regex_target_consent (targetKind, targetId, allowed, updatedAt) " +
        "VALUES ('character', x'$OLD_TARGET', 1, 12)",
    )
  }

  private companion object {
    const val CHAT = "0192f6a0d4c37a1b8c2d3e4f5a6b8000"
    const val OLD_SCRIPT = "0192f6a0d4c37a1b8c2d3e4f5a6b8001"
    const val OLD_TARGET = "0192f6a0d4c37a1b8c2d3e4f5a6b8002"
  }
}
