package dev.marzahn.gloriana.logic.connection.storage

import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.storage.MigrationHarness
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class ContextSizeFromHostMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun theContextSizeAndMaximumReplyTokensLeaveAndEveryOtherValueStays() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 7) { connection ->
      connection.execSQL(
        "INSERT INTO connections (id, name, nameKey, format, baseUrl, model, contextSize, maxReplyTokens, " +
          "streaming, includeUsage, timeoutSeconds, samplers, customBody, headers, apiKey, position, updatedAt) " +
          "VALUES (x'$ROW_ID', 'Local', 'local', 'AnthropicMessages', 'http://192.168.1.4:8080/v1', 'claude', " +
          "200000, 8000, 0, 1, 120, '{\"temperature\":0.7}', '{\"thinking\":{\"type\":\"on\"}}', " +
          "'[{\"name\":\"X-Org\",\"sealedValue\":\"AQID\"}]', 'BAUG', 3, 42)",
      )
    }

    val row = harness.migrateToLatest { database -> database.connectionDao().observeAll().first().single() }

    assertEquals(
      ConnectionEntity(
        id = Uuid.parseHex(ROW_ID),
        name = "Local",
        nameKey = "local",
        format = "AnthropicMessages",
        baseUrl = "http://192.168.1.4:8080/v1",
        model = "claude",
        hostContextTokens = null,
        streaming = false,
        includeUsage = true,
        timeoutSeconds = 120,
        samplers = """{"temperature":0.7}""",
        customBody = """{"thinking":{"type":"on"}}""",
        headers = """[{"name":"X-Org","sealedValue":"AQID"}]""",
        apiKey = "BAUG",
        position = 3,
        tokenFactor = 1.0,
        updatedAt = 42,
      ),
      row,
    )
  }

  private companion object {
    const val ROW_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c01"
  }
}
