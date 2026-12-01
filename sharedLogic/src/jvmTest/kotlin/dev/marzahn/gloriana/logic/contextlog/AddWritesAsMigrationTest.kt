package dev.marzahn.gloriana.logic.contextlog

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class AddWritesAsMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aLogFromBeforeWritesAsNoOneAndKeepsItsSummary() = runTest {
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
    helper.runMigrationsAndValidate(CONTEXT_LOG_VERSION, listOf(AddWritesAs)).close()

    val database = desktopContextLogDatabase(dataDirectory)
    val summary = try {
      database.contextLogDao().summaries(Uuid.parseHex(CHAT_ID)).first().single()
    } finally {
      database.close()
    }

    assertEquals(Triple("Hello", "", 12), Triple(summary.latestMessage, summary.writesAs, summary.totalTokens))
  }

  private companion object {
    const val CHAT_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c01"
    const val LOG_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c02"
  }
}
