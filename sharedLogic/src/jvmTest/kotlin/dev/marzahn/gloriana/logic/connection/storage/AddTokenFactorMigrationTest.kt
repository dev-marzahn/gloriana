package dev.marzahn.gloriana.logic.connection.storage

import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.storage.MigrationHarness
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class AddTokenFactorMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun everyConnectionStartsAtANeutralFactorAndKeepsEveryOtherValue() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 8) { connection ->
      listOf(FIRST_ID to "Local", SECOND_ID to "Remote").forEachIndexed { position, (id, name) ->
        connection.execSQL(
          "INSERT INTO connections (id, name, nameKey, format, baseUrl, model, hostContextTokens, streaming, " +
            "includeUsage, timeoutSeconds, samplers, customBody, headers, apiKey, position, updatedAt) " +
            "VALUES (x'$id', '$name', '${name.lowercase()}', 'OpenAiChatCompletions', 'https://api.example.com/v1', " +
            "'gpt-4o', 128000, 1, 1, 60, '{}', '{}', '[]', 'BAUG', $position, 42)",
        )
      }
    }

    val rows = harness.migrateToLatest { database -> database.connectionDao().observeAll().first() }

    assertEquals(listOf("Local" to 1.0, "Remote" to 1.0), rows.map { it.name to it.tokenFactor })
    assertEquals(listOf(128_000, 128_000), rows.map { it.hostContextTokens })
    assertEquals(listOf(42L, 42L), rows.map { it.updatedAt })
  }

  @Test
  fun theColumnDefaultIsTheNeutralFactor() {
    assertEquals(TokenFactor.Neutral.value, NEUTRAL_TOKEN_FACTOR.toDouble())
  }

  private companion object {
    const val FIRST_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c01"
    const val SECOND_ID = "0192f6a0d4c37a1b8c2d3e4f5a6b7c02"
  }
}
