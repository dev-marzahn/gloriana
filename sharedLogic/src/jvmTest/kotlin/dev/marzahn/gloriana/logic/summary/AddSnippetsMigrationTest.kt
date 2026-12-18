package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.connection.ConnectionPick
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.storage.DefaultConnection
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.storage.MigrationHarness
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.variableRepository
import dev.marzahn.gloriana.logic.summary.storage.SnippetEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class AddSnippetsMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aVersionThirteenLibraryKeepsItsRowsAndStoresSnippetsAndSummarySettingsAfterTheMigration() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 13, ::storeALibrary)

    val savedSettings = SummarySettings(
      verbatimMessages = 12,
      verbatimTokens = 2_000,
      snippetMessages = 4,
      layerSize = 6,
      promoted = 3,
      layers = 4,
      summaryPrompt = "Keep only plot points.",
      summaryConnection = ConnectionPick.CurrentChat,
    )

    val migrated = harness.migrateToLatest { database ->
      val clock = UpdatedAtClock(TestClock(epochMillis = 1_000))
      val librarySettings = LibrarySettings(database, clock)
      val connections = ConnectionLookup(
        database.connectionDao(),
        DefaultConnection(database, librarySettings, database.connectionDao()),
      )
      val settings = SummarySettingsStore(database, librarySettings, connections)
      assertEquals(SummarySettingsSave.Saved, settings.save(savedSettings))
      val snippet = SnippetEntity(
        id = UuidV7IdFactory.newId(),
        chatId = id(CHAT),
        layer = 0,
        position = 0,
        text = "Ada greeted Wren.",
        staleMark = null,
        edited = false,
        firstPosition = 0,
        lastPosition = 1,
        coveredBy = null,
        updatedAt = clock.updatedAt(previous = null),
      )
      database.snippetDao().insert(snippet)
      Migrated(
        personas = database.personaDao().placedRows().map { it.id },
        characters = database.characterDao().summaries().first().map { it.name },
        messages = database.chatDao().observeShownMessages(id(CHAT)).first().size,
        variables = database.variableRepository(clock).global(),
        settings = settings.current(),
        summary = database.snippetDao().summary(id(CHAT)).map(SnippetEntity::toSnippet),
        savedSnippet = snippet.toSnippet(),
      )
    }

    assertEquals(listOf(id(WREN)), migrated.personas)
    assertEquals(listOf("Ada"), migrated.characters)
    assertEquals(2, migrated.messages)
    assertEquals(mapOf("day" to "1"), migrated.variables)
    assertEquals(savedSettings, migrated.settings)
    assertEquals(listOf(migrated.savedSnippet), migrated.summary)
  }

  private fun storeALibrary(connection: SQLiteConnection) {
    connection.execSQL(
      "INSERT INTO personas (id, name, description, personaLabel, personaNote, position, updatedAt) " +
        "VALUES (x'$WREN', 'Wren', '', '', '', 0, 10)",
    )
    connection.execSQL(
      "INSERT INTO characters (id, name, nickname, description, personality, scenario, firstMessage, " +
        "exampleMessages, creator, characterVersion, creatorNotes, systemPrompt, postHistoryInstructions, " +
        "keptFields, cardJson, nameKey, creatorKey, importedAt, updatedAt, cardLorebookNone) VALUES " +
        "(x'$ADA', 'Ada', '', '', '', '', '', '', '', '', '', '', '', '{}', '{}', 'ada', '', 10, 11, 0)",
    )
    connection.execSQL(
      "INSERT INTO chats (id, title, personaId, presetId, connectionId, updatedAt) " +
        "VALUES (x'$CHAT', 'Chat', x'$WREN', x'$WREN', NULL, 12)",
    )
    connection.execSQL(
      "INSERT INTO chat_characters (chatId, characterId, position, updatedAt) VALUES (x'$CHAT', x'$ADA', 0, 12)",
    )
    connection.execSQL(
      "INSERT INTO messages (id, chatId, position, role, speakingCharacterId, hidden, shownSwipe, updatedAt) " +
        "VALUES (x'$FIRST_ASK', x'$CHAT', 0, 'user', NULL, 0, 0, 13), " +
        "(x'$FIRST_REPLY', x'$CHAT', 1, 'character', x'$ADA', 0, 0, 14)",
    )
    connection.execSQL(
      "INSERT INTO swipes (id, messageId, swipeIndex, text, reasoning, state, updatedAt, failedLogId, superseded) " +
        "VALUES (x'$SWIPE_ONE', x'$FIRST_ASK', 0, 'Hi', '', 'complete', 15, NULL, 0), " +
        "(x'$SWIPE_TWO', x'$FIRST_REPLY', 0, 'Hello', '', 'complete', 16, NULL, 0)",
    )
    connection.execSQL(
      "INSERT INTO global_variables (id, name, value, updatedAt) VALUES (x'$VAR_ONE', 'day', '1', 17)",
    )
  }

  private data class Migrated(
    val personas: List<Uuid>,
    val characters: List<String>,
    val messages: Int,
    val variables: Map<String, String>,
    val settings: SummarySettings,
    val summary: List<Snippet>,
    val savedSnippet: Snippet,
  )

  private companion object {
    const val WREN = "0192f6a0d4c37a1b8c2d3e4f5a6b7c01"
    const val ADA = "0192f6a0d4c37a1b8c2d3e4f5a6b7c02"
    const val CHAT = "0192f6a0d4c37a1b8c2d3e4f5a6b7c03"
    const val FIRST_ASK = "0192f6a0d4c37a1b8c2d3e4f5a6b7c04"
    const val FIRST_REPLY = "0192f6a0d4c37a1b8c2d3e4f5a6b7c05"
    const val SWIPE_ONE = "0192f6a0d4c37a1b8c2d3e4f5a6b7d01"
    const val SWIPE_TWO = "0192f6a0d4c37a1b8c2d3e4f5a6b7d02"
    const val VAR_ONE = "0192f6a0d4c37a1b8c2d3e4f5a6b7e01"

    fun id(hex: String) = Uuid.parseHex(hex)
  }
}
