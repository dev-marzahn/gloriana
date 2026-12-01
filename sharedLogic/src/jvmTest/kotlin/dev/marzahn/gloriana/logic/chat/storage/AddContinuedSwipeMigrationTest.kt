package dev.marzahn.gloriana.logic.chat.storage

import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.storage.MigrationHarness
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class AddContinuedSwipeMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aDraftFromBeforeContinuesNoSwipeAndKeepsItsText() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 9) { connection ->
      connection.execSQL(
        "INSERT INTO chats (id, title, personaId, presetId, connectionId, updatedAt) " +
          "VALUES (x'$CHAT_ID', 'Chat', x'$CHAT_ID', x'$CHAT_ID', NULL, 1)",
      )
      connection.execSQL(
        "INSERT INTO messages (id, chatId, position, role, speakingCharacterId, hidden, shownSwipe, updatedAt) " +
          "VALUES (x'$MESSAGE_ID', x'$CHAT_ID', 0, 'Character', NULL, 0, 0, 1)",
      )
      connection.execSQL(
        "INSERT INTO swipe_drafts (id, messageId, text, reasoning, updatedAt) " +
          "VALUES (x'$DRAFT_ID', x'$MESSAGE_ID', 'Half a reply', 'thinking', 42)",
      )
    }

    val drafts = harness.migrateToLatest { database -> database.swipeDraftDao().all() }

    assertEquals(
      listOf(Triple("Half a reply", "thinking", null)),
      drafts.map { Triple(it.text, it.reasoning, it.continuesSwipe) },
    )
    assertEquals(listOf(42L), drafts.map { it.updatedAt })
  }

  private companion object {
    const val CHAT_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c01"
    const val MESSAGE_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c02"
    const val DRAFT_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c03"
  }
}
