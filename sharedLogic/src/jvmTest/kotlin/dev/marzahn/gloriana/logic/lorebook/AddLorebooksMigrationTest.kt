package dev.marzahn.gloriana.logic.lorebook

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.chat.FailedNewSwipe
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.MigrationHarness
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.tagLinkStore
import dev.marzahn.gloriana.logic.storage.variableRepository
import dev.marzahn.gloriana.logic.variables.storage.GlobalVariableEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class AddLorebooksMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aVersionTwelveLibraryKeepsItsRowsAndStoresLorebooksAndVariablesAfterTheMigration() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 12, ::storeALibrary)
    val harbor = lorebook()

    val migrated = harness.migrateToLatest { database ->
      val clock = UpdatedAtClock(TestClock(epochMillis = 1_000))
      LorebookWrites(
        database,
        database.lorebookDao(),
        database.lorebookAttachmentDao(),
        database.lorebookTimedStateDao(),
        clock,
        Faults.None,
        database.tagLinkStore(clock),
      ).insert(harbor, folderId = null)
      database.variableDao().upsertGlobal(listOf(GlobalVariableEntity(Uuid.random(), "day", "1", 1_000)))
      migratedRows(database, harbor.id, clock)
    }

    assertEquals(
      Migrated(
        personas = listOf(id(WREN)),
        characters = listOf("Ada"),
        chatsWithAda = listOf(id(CHAT)),
        messages = listOf(
          Shown(
            MessageRole.User,
            Swipe(id(swipe(1)), 0, "Hi", "", SwipeEnd.Complete),
            swipes = 1,
            failedNewSwipe = null,
          ),
          Shown(
            MessageRole.Character,
            Swipe(id(swipe(2)), 0, "Hello", "", SwipeEnd.Complete),
            swipes = 2,
            failedNewSwipe = FailedNewSwipe(id(swipe(3)), id(NEW_SWIPE_LOG)),
          ),
          Shown(
            MessageRole.User,
            Swipe(id(swipe(4)), 0, "Go on", "", SwipeEnd.Complete),
            swipes = 1,
            failedNewSwipe = null,
          ),
          Shown(
            MessageRole.Character,
            Swipe(id(swipe(5)), 0, "Half", "thinking", SwipeEnd.Failed(id(SHOWN_LOG))),
            swipes = 2,
            failedNewSwipe = null,
          ),
        ),
        lorebook = harbor,
        variables = mapOf("day" to "1"),
      ),
      migrated,
    )
  }

  private fun storeALibrary(connection: SQLiteConnection) {
    connection.execSQL(
      "INSERT INTO personas (id, name, description, personaLabel, personaNote, position, updatedAt) " +
        "VALUES (x'$WREN', 'Wren', '', '', '', 0, 10)",
    )
    connection.execSQL(
      "INSERT INTO characters (id, name, nickname, description, personality, scenario, firstMessage, " +
        "exampleMessages, creator, characterVersion, creatorNotes, systemPrompt, postHistoryInstructions, " +
        "keptFields, cardJson, nameKey, creatorKey, importedAt, updatedAt) VALUES " +
        "(x'$ADA', 'Ada', '', '', '', '', '', '', '', '', '', '', '', '{}', '{}', 'ada', '', 10, 11)",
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
        "(x'$FIRST_REPLY', x'$CHAT', 1, 'character', x'$ADA', 0, 0, 14), " +
        "(x'$SECOND_ASK', x'$CHAT', 2, 'user', NULL, 0, 0, 15), " +
        "(x'$SECOND_REPLY', x'$CHAT', 3, 'character', x'$ADA', 0, 0, 16)",
    )
    connection.execSQL(
      "INSERT INTO swipes (id, messageId, swipeIndex, text, reasoning, state, updatedAt, failedLogId, superseded) " +
        "VALUES (x'${swipe(1)}', x'$FIRST_ASK', 0, 'Hi', '', 'complete', 17, NULL, 0), " +
        "(x'${swipe(2)}', x'$FIRST_REPLY', 0, 'Hello', '', 'complete', 18, NULL, 0), " +
        "(x'${swipe(3)}', x'$FIRST_REPLY', 1, '', '', 'failed', 19, x'$NEW_SWIPE_LOG', 0), " +
        "(x'${swipe(4)}', x'$SECOND_ASK', 0, 'Go on', '', 'complete', 20, NULL, 0), " +
        "(x'${swipe(5)}', x'$SECOND_REPLY', 0, 'Half', 'thinking', 'failed', 21, x'$SHOWN_LOG', 0), " +
        "(x'${swipe(6)}', x'$SECOND_REPLY', 1, '', '', 'failed', 22, x'$SUPERSEDED_LOG', 1)",
    )
  }

  private suspend fun migratedRows(database: GlorianaDatabase, lorebookId: Uuid, clock: UpdatedAtClock) = Migrated(
    personas = database.personaDao().placedRows().map { it.id },
    characters = database.characterDao().summaries().first().map { it.name },
    chatsWithAda = database.chatReferenceDao().chatsWithCharacter(id(ADA)),
    messages = database.chatDao().observeShownMessages(id(CHAT)).first().map { it.toMessage() }.map {
      Shown(it.role, it.shown, it.swipeCount, it.failedNewSwipe)
    },
    lorebook = database.lorebookDao().observe(lorebookId).first()?.toLorebook(),
    variables = database.variableRepository(clock).global(),
  )

  private data class Shown(
    val role: MessageRole,
    val swipe: Swipe,
    val swipes: Int,
    val failedNewSwipe: FailedNewSwipe?,
  )

  private data class Migrated(
    val personas: List<Uuid>,
    val characters: List<String>,
    val chatsWithAda: List<Uuid>,
    val messages: List<Shown>,
    val lorebook: Lorebook?,
    val variables: Map<String, String>,
  )

  private companion object {
    const val WREN = "0192f6a0d4c37a1b8c2d3e4f5a6b7c01"
    const val ADA = "0192f6a0d4c37a1b8c2d3e4f5a6b7c02"
    const val CHAT = "0192f6a0d4c37a1b8c2d3e4f5a6b7c03"
    const val FIRST_ASK = "0192f6a0d4c37a1b8c2d3e4f5a6b7c04"
    const val FIRST_REPLY = "0192f6a0d4c37a1b8c2d3e4f5a6b7c05"
    const val SECOND_ASK = "0192f6a0d4c37a1b8c2d3e4f5a6b7c06"
    const val SECOND_REPLY = "0192f6a0d4c37a1b8c2d3e4f5a6b7c07"
    const val NEW_SWIPE_LOG = "0192f6a0d4c37a1b8c2d3e4f5a6b7c08"
    const val SHOWN_LOG = "0192f6a0d4c37a1b8c2d3e4f5a6b7c09"
    const val SUPERSEDED_LOG = "0192f6a0d4c37a1b8c2d3e4f5a6b7c0a"

    fun swipe(number: Int) = "0192f6a0d4c37a1b8c2d3e4f5a6b7d0$number"

    fun id(hex: String) = Uuid.parseHex(hex)
  }
}
