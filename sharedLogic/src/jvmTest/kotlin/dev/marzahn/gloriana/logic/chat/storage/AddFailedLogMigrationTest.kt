package dev.marzahn.gloriana.logic.chat.storage

import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.chat.FailedNewSwipe
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.storage.MigrationHarness
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class AddFailedLogMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aChatFromBeforeKeepsEveryMessageAndSwipeAndNamesNoLog() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 10) { connection ->
      connection.execSQL(
        "INSERT INTO chats (id, title, personaId, presetId, connectionId, updatedAt) " +
          "VALUES (x'$CHAT_ID', 'Chat', x'$CHAT_ID', x'$CHAT_ID', NULL, 1)",
      )
      connection.execSQL(
        "INSERT INTO messages (id, chatId, position, role, speakingCharacterId, hidden, shownSwipe, updatedAt) " +
          "VALUES (x'$USER_MESSAGE_ID', x'$CHAT_ID', 0, 'user', NULL, 0, 0, 1), " +
          "(x'$REPLY_ID', x'$CHAT_ID', 1, 'character', NULL, 0, 0, 2)",
      )
      connection.execSQL(
        "INSERT INTO swipes (id, messageId, swipeIndex, text, reasoning, state, updatedAt) " +
          "VALUES (x'$USER_SWIPE_ID', x'$USER_MESSAGE_ID', 0, 'Hello', '', 'complete', 3), " +
          "(x'$FAILED_SWIPE_ID', x'$REPLY_ID', 0, 'Half', 'thinking', 'failed', 4), " +
          "(x'$NEW_SWIPE_ID', x'$REPLY_ID', 1, '', '', 'failed', 5)",
      )
    }

    val messages = harness.migrateToLatest { database ->
      database.chatDao().observeShownMessages(Uuid.parseHex(CHAT_ID)).first().map { it.toMessage() }
    }

    assertEquals(
      listOf(
        MessageRole.User to Swipe(Uuid.parseHex(USER_SWIPE_ID), 0, "Hello", "", SwipeEnd.Complete),
        MessageRole.Character to
          Swipe(Uuid.parseHex(FAILED_SWIPE_ID), 0, "Half", "thinking", SwipeEnd.Failed(logId = null)),
      ),
      messages.map { it.role to it.shown },
    )
    assertEquals(listOf(1, 2), messages.map { it.swipeCount })
    assertEquals(
      listOf(null, FailedNewSwipe(Uuid.parseHex(NEW_SWIPE_ID), logId = null)),
      messages.map { it.failedNewSwipe },
    )
  }

  private companion object {
    const val CHAT_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c01"
    const val USER_MESSAGE_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c02"
    const val REPLY_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c03"
    const val USER_SWIPE_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c04"
    const val FAILED_SWIPE_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c05"
    const val NEW_SWIPE_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c06"
  }
}
