package dev.marzahn.gloriana.logic.storage

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.rendering.storage.BlockStateRepository
import dev.marzahn.gloriana.logic.rendering.storage.ChatScriptsAllowed
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.rendering.storage.TierOverrideRepository
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.settings.JavaScriptLevels
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class AddAdvancedRenderingMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aVersionSixteenLibraryKeepsItsRowsAndStoresAdvancedRenderingRowsAfterTheMigration() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 16, ::storeVersionSixteenLibrary)
    val set = sampleSet()

    val migrated = harness.migrateToLatest { database -> writeAndReadMigrated(database, set) }

    assertEquals(listOf(id(WREN)), migrated.personas)
    assertEquals(AssetHash.parsedOrNull(WREN_AVATAR), migrated.wrenAvatar)
    assertEquals(listOf("Ada"), migrated.characters)
    assertEquals(2, migrated.messages)
    assertEquals(1, migrated.snippets)
    assertEquals(JavaScriptLevel.Off, migrated.defaultJsLevel)
    assertEquals(JavaScriptLevel.ChatAfterFirstScript, migrated.savedJsLevel)
    assertEquals(set, migrated.savedSet)
    assertEquals(listOf(set), migrated.chatSets)
    assertEquals(RenderingTier.Web, migrated.chatTier)
    assertEquals(RenderingTier.Native, migrated.messageTier)
    assertTrue(migrated.scriptsAllowed)
    assertEquals(
      mapOf(BlockKind.Reasoning to true, BlockKind.Html("Inventory") to false),
      migrated.blockStates,
    )
  }

  private suspend fun writeAndReadMigrated(database: GlorianaDatabase, set: RegexSet): Migrated {
    val clock = UpdatedAtClock(TestClock(epochMillis = 2_000))
    val tombstones = Tombstones(database, clock)
    val settings = JavaScriptLevels(LibrarySettings(database, clock))
    val defaultJsLevel = settings.current()
    assertNull(settings.choose(JavaScriptLevel.ChatAfterFirstScript))

    val regexRepo = RegexSetRepository(
      database,
      database.regexSetDao(),
      ChatLookup(database.chatDao()),
      clock,
      tombstones,
    )
    regexRepo.save(set)
    regexRepo.attachToChat(id(CHAT), set.id)

    val renderingDao = database.renderingStorageDao()
    val tiers = TierOverrideRepository(database, renderingDao, UuidV7IdFactory, clock, tombstones)
    tiers.setChatOverride(id(CHAT), RenderingTier.Web)
    tiers.setMessageOverride(id(CHAT), id(FIRST_REPLY), RenderingTier.Native)

    val scriptsAllowed = ChatScriptsAllowed(database, renderingDao, UuidV7IdFactory, clock)
    scriptsAllowed.setAllowed(id(CHAT), allowed = true)

    val blocks = BlockStateRepository(database, renderingDao, UuidV7IdFactory, clock)
    blocks.setOpen(id(CHAT), BlockKind.Reasoning, open = true)
    blocks.setOpen(id(CHAT), BlockKind.Html("Inventory"), open = false)

    return Migrated(
      personas = database.personaDao().placedRows().map { it.id },
      wrenAvatar = database.personaDao().find(id(WREN))?.persona?.fields?.avatar,
      characters = database.characterDao().summaries().first().map { it.name },
      messages = database.chatDao().observeShownMessages(id(CHAT)).first().size,
      snippets = database.snippetDao().summary(id(CHAT)).size,
      defaultJsLevel = defaultJsLevel,
      savedJsLevel = settings.current(),
      savedSet = regexRepo.find(set.id),
      chatSets = regexRepo.forChat(id(CHAT)),
      chatTier = tiers.chatOverride(id(CHAT)),
      messageTier = tiers.messageOverride(id(FIRST_REPLY)),
      scriptsAllowed = scriptsAllowed.isAllowed(id(CHAT)),
      blockStates = blocks.statesForChat(id(CHAT)),
    )
  }

  private fun sampleSet() = RegexSet(
    id = UuidV7IdFactory.newId(),
    name = "Colouring",
    scripts = listOf(
      RegexScript(
        id = UuidV7IdFactory.newId(),
        sourceId = "st-script-1",
        scriptName = "Colour dialogue",
        findRegex = """/"([^"]+)"/g""",
        replaceString = """<span style="color:gold">"$1"</span>""",
        trimStrings = listOf("trim-me"),
        placement = listOf(2, 6),
        disabled = false,
        markdownOnly = true,
        promptOnly = false,
        runOnEdit = true,
        substituteRegex = 1,
        minDepth = 0,
        maxDepth = 10,
        summarisationOnly = true,
        extra = JsonObject(mapOf("preserved" to JsonPrimitive("yes"))),
      ),
    ),
  )

  private fun storeVersionSixteenLibrary(connection: SQLiteConnection) {
    connection.execSQL(
      "INSERT INTO personas (id, name, description, personaLabel, personaNote, avatarHash, position, updatedAt) " +
        "VALUES (x'$WREN', 'Wren', '', '', '', '$WREN_AVATAR', 0, 10)",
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
      "INSERT INTO snippets (id, chatId, layer, position, text, edited, firstPosition, lastPosition, " +
        "coveredBy, updatedAt, staleCause, staleMarkedAt) VALUES " +
        "(x'$SNIPPET_ONE', x'$CHAT', 0, 0, 'Ada greeted Wren.', 0, 0, 1, NULL, 17, NULL, NULL)",
    )
  }

  private data class Migrated(
    val personas: List<Uuid>,
    val wrenAvatar: AssetHash?,
    val characters: List<String>,
    val messages: Int,
    val snippets: Int,
    val defaultJsLevel: JavaScriptLevel,
    val savedJsLevel: JavaScriptLevel,
    val savedSet: RegexSet?,
    val chatSets: List<RegexSet>,
    val chatTier: RenderingTier?,
    val messageTier: RenderingTier?,
    val scriptsAllowed: Boolean,
    val blockStates: Map<BlockKind, Boolean>,
  )

  private companion object {
    const val WREN = "0192f6a0d4c37a1b8c2d3e4f5a6b7c01"
    const val WREN_AVATAR = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    const val ADA = "0192f6a0d4c37a1b8c2d3e4f5a6b7c02"
    const val CHAT = "0192f6a0d4c37a1b8c2d3e4f5a6b7c03"
    const val FIRST_ASK = "0192f6a0d4c37a1b8c2d3e4f5a6b7c04"
    const val FIRST_REPLY = "0192f6a0d4c37a1b8c2d3e4f5a6b7c05"
    const val SWIPE_ONE = "0192f6a0d4c37a1b8c2d3e4f5a6b7d01"
    const val SWIPE_TWO = "0192f6a0d4c37a1b8c2d3e4f5a6b7d02"
    const val SNIPPET_ONE = "0192f6a0d4c37a1b8c2d3e4f5a6b7f01"

    fun id(hex: String) = Uuid.parseHex(hex)
  }
}
