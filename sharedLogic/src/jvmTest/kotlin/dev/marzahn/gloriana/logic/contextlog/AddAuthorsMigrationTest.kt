package dev.marzahn.gloriana.logic.contextlog

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.testing.guardedContextLogDatabase
import dev.marzahn.gloriana.logic.tokens.CountKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class AddAuthorsMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aLogFromBeforeAnswersTheUserWritesAsNoOneAndKeepsItsSummary() = runTest {
    val helper = MigrationTestHelper(
      schemaDirectoryPath = Path(checkNotNull(System.getProperty("gloriana.roomSchemas"))),
      databasePath = dataDirectory.resolve(CONTEXT_LOG_FILE_NAME),
      driver = BundledSQLiteDriver(),
      databaseClass = ContextLogDatabase::class,
      databaseFactory = ::ContextLogDatabase_Impl,
    )
    helper.createDatabase(version = 1).use { connection ->
      connection.execSQL(
        "INSERT INTO context_logs " +
          "(id, chatId, sentAt, kind, failure, model, totalTokens, totalKind, latestMessage, details) " +
          "VALUES (x'$LOG_ID', x'$CHAT_ID', 42, 'Reply', NULL, 'model-1', 12, 'Exact', 'Hello', '{}')",
      )
    }
    helper.runMigrationsAndValidate(CONTEXT_LOG_VERSION, listOf(AddAuthors, NullableReplyMetadata)).close()

    val database = guardedContextLogDatabase(dataDirectory)
    val summary = try {
      database.contextLogDao().summaries(Uuid.parseHex(CHAT_ID)).first().single()
    } finally {
      database.close()
    }

    val before = ContextLogSummaryColumns(
      id = Uuid.parseHex(LOG_ID),
      chatId = Uuid.parseHex(CHAT_ID),
      sentAt = 42,
      kind = RequestKind.Reply,
      failure = null,
      model = "model-1",
      totalTokens = 12,
      totalKind = CountKind.Exact,
      latestMessage = "Hello",
      latestMessageBy = MessageRole.User,
      writesAs = "",
    )
    assertEquals(before, summary)
  }

  private companion object {
    const val CHAT_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c01"
    const val LOG_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c02"
  }
}
