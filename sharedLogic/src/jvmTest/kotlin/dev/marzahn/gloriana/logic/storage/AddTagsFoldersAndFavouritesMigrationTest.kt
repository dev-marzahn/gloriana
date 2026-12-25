package dev.marzahn.gloriana.logic.storage

import androidx.room.useReaderConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.folders.ItemFolderResult
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.storage.TagWrites
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class AddTagsFoldersAndFavouritesMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aVersionNineteenLibraryMigratesKeptCardTagsIntoSharedCaseInsensitiveTags() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 19, ::seedVersionNineteen)

    harness.migrateToLatest { database ->
      val clock = UpdatedAtClock(TestClock(epochMillis = 5_000))
      val tables = database.libraryItemTables()
      val tombstones = Tombstones(database, clock)
      val tagWrites = TagWrites(database, database.tagDao(), tables, UuidV7IdFactory, clock, tombstones)
      val tags = TagRepository(database.tagDao(), tagWrites)
      val folders = FolderRepository(database, database.folderDao(), tables, UuidV7IdFactory, clock, tombstones)
      val favourites = FavouriteRepository(database, tables, clock)

      val char1 = Uuid.parseHex(CHAR_1)
      val char2 = Uuid.parseHex(CHAR_2)
      val char3 = Uuid.parseHex(CHAR_3)
      val char4 = Uuid.parseHex(CHAR_4)
      val char5 = Uuid.parseHex(CHAR_5)
      val personaId = Uuid.parseHex(PERSONA)
      val lorebookId = Uuid.parseHex(LOREBOOK)
      val presetId = Uuid.parseHex(PRESET)

      val allTags = tags.tags().first()
      assertEquals(listOf("Dark", "Fantasy", "Recovered", "Sci-Fi"), allTags.map { it.name })

      val char1Tags = tags.currentTagsOf(LibraryItemKind.Character, char1)
      val char2Tags = tags.currentTagsOf(LibraryItemKind.Character, char2)
      assertEquals(listOf("Fantasy", "Dark"), char1Tags.map { it.name })
      assertEquals(listOf("Fantasy", "Sci-Fi"), char2Tags.map { it.name })
      assertEquals(
        char1Tags.first { it.name == "Fantasy" }.id,
        char2Tags.first { it.name == "Fantasy" }.id,
      )
      assertEquals(emptyList(), tags.currentTagsOf(LibraryItemKind.Character, char3))
      assertEquals(listOf("Recovered"), tags.currentTagsOf(LibraryItemKind.Character, char4).map { it.name })
      assertEquals(emptyList(), tags.currentTagsOf(LibraryItemKind.Character, char5))

      assertEquals("Dark Fantasy", tagsTextOf(database, "characters", char1))
      assertEquals("Fantasy Sci-Fi", tagsTextOf(database, "characters", char2))
      assertEquals("", tagsTextOf(database, "characters", char3))
      assertEquals("Recovered", tagsTextOf(database, "characters", char4))
      assertEquals("", tagsTextOf(database, "characters", char5))
      assertEquals("", tagsTextOf(database, "personas", personaId))
      assertEquals("", tagsTextOf(database, "lorebooks", lorebookId))

      assertNull(folders.folderOf(LibraryItemKind.Character, char1).first())
      assertNull(folders.folderOf(LibraryItemKind.Preset, presetId).first())
      assertFalse(favourites.isFavourite(FavouriteKind.Character, char1).first())
      assertFalse(favourites.isFavourite(FavouriteKind.Persona, personaId).first())
      assertFalse(favourites.isFavourite(FavouriteKind.Lorebook, lorebookId).first())

      val folder = assertIs<FolderCreateResult.Created>(folders.create(LibraryItemKind.Preset, "Migrated")).folder
      assertEquals(ItemFolderResult.Moved, folders.moveItem(LibraryItemKind.Preset, presetId, folder.id))
      assertEquals(folder.id, folders.folderOf(LibraryItemKind.Preset, presetId).first())
    }
  }

  @Test
  fun tagsComeFromTheCardsOwnJsonOnlyWhereTheKeptOnesCannotBeRead() = runTest {
    val card = """{"spec":"chara_card_v3","data":{"name":"A","tags":["In data"]},"tags":["At root"]}"""
    val cases = listOf(
      Triple("{}", card, emptyList()),
      Triple("""{"tags":["Kept"],"source":["b"],"creationDate":5}""", card, listOf("Kept")),
      Triple("""{"tags":["Kept",2]}""", card, listOf("In data")),
      Triple("""{"tags":null}""", card, listOf("In data")),
      Triple("", card, listOf("In data")),
      Triple("", """{"data":{"name":"A","tags":["In data"]},"tags":["At root"]}""", listOf("At root")),
      Triple("", """{"spec":null,"data":{"name":"A","tags":["In data"]},"tags":["At root"]}""", listOf("At root")),
      Triple("", """{"spec":"x","data":{"name":5,"tags":["In data"]},"tags":["At root"]}""", listOf("At root")),
      Triple("", """{"spec":"x","data":["name"],"tags":["At root"]}""", listOf("At root")),
      Triple("", """{"tags":["One",2,null,["x"],"Two \"q\" é\u00e9"]}""", listOf("One", "Two \"q\" éé")),
      Triple("", """{"tags":["One"],"depth":NaN}""", listOf("One")),
      Triple("", """{"tags":"One"}""", emptyList()),
      Triple("", """[{"tags":["One"]}]""", emptyList()),
    )
    val ids = cases.map { Uuid.random() }
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 19) { connection ->
      cases.zip(ids).forEachIndexed { index, (case, id) ->
        val (keptFields, cardJson) = case
        insertCharacter(connection, CharacterAtNineteen(id, "A", keptFields, cardJson, importedAt = index.toLong()))
      }
    }

    harness.migrateToLatest { database ->
      cases.zip(ids).forEach { (case, id) ->
        val (keptFields, cardJson, expected) = case
        assertEquals(expected, characterTagsOf(database, id), "$keptFields $cardJson")
      }
    }
  }

  private suspend fun characterTagsOf(database: GlorianaDatabase, id: Uuid): List<String> =
    database.useReaderConnection { connection ->
      connection.usePrepared(
        "SELECT name FROM item_tags JOIN tags ON tags.id = tagId " +
          "WHERE itemKind = 'character' AND itemId = ? ORDER BY position",
      ) { statement ->
        statement.bindBlob(1, id.toByteArray())
        buildList { while (statement.step()) add(statement.getText(0)) }
      }
    }

  private fun seedVersionNineteen(connection: SQLiteConnection) {
    listOf(
      CharacterAtNineteen(
        id = Uuid.parseHex(CHAR_1),
        name = "Brannoc",
        keptFields = """{"tags":["  Fantasy ","Dark","","   ","fantasy"]}""",
        cardJson = """{"spec":"chara_card_v3","data":{"name":"Brannoc","tags":["Fantasy","Dark"]}}""",
        importedAt = 10,
      ),
      CharacterAtNineteen(
        id = Uuid.parseHex(CHAR_2),
        name = "Isolde",
        keptFields = """{"tags":["fantasy","Sci-Fi"]}""",
        cardJson = """{"spec":"chara_card_v3","data":{"name":"Isolde","tags":["fantasy","Sci-Fi"]}}""",
        importedAt = 20,
      ),
      CharacterAtNineteen(
        id = Uuid.parseHex(CHAR_3),
        name = "Empty",
        keptFields = """{"tags":[]}""",
        cardJson = """{"spec":"chara_card_v3","data":{"name":"Empty"}}""",
        importedAt = 30,
      ),
      CharacterAtNineteen(
        id = Uuid.parseHex(CHAR_4),
        name = "Fallback",
        keptFields = """{"tags": 5}""",
        cardJson = """{"spec":"chara_card_v3","data":{"name":"Fallback","tags":["Recovered"]}}""",
        importedAt = 40,
      ),
      CharacterAtNineteen(
        id = Uuid.parseHex(CHAR_5),
        name = "Broken",
        keptFields = """not-json""",
        cardJson = """not-json""",
        importedAt = 50,
      ),
    ).forEach { insertCharacter(connection, it) }
    connection.execSQL(
      "INSERT INTO personas (id, name, description, personaLabel, personaNote, avatarHash, position, updatedAt) " +
        "VALUES (x'$PERSONA', 'Aria', '', '', '', NULL, 0, 10)",
    )
    connection.execSQL(
      "INSERT INTO lorebooks (id, name, global, extra, createdAt, updatedAt) " +
        "VALUES (x'$LOREBOOK', 'Atlas', 0, '{}', 10, 10)",
    )
    connection.execSQL(
      "INSERT INTO presets (id, name, wrappers, sourceJson, position, updatedAt) " +
        "VALUES (x'$PRESET', 'Default', '{}', '{}', 0, 10)",
    )
  }

  private class CharacterAtNineteen(
    val id: Uuid,
    val name: String,
    val keptFields: String,
    val cardJson: String,
    val importedAt: Long,
  )

  private fun insertCharacter(connection: SQLiteConnection, character: CharacterAtNineteen) {
    connection.prepare(
      "INSERT INTO characters (id, name, nickname, description, personality, scenario, firstMessage, " +
        "exampleMessages, creator, characterVersion, creatorNotes, systemPrompt, postHistoryInstructions, " +
        "avatarHash, keptFields, cardJson, nameKey, creatorKey, importedAt, updatedAt, cardLorebookNone) " +
        "VALUES (?, ?, '', '', '', '', '', '', '', '', '', '', '', NULL, ?, ?, ?, '', ?, ?, 0)",
    ).use { statement ->
      statement.bindBlob(1, character.id.toByteArray())
      statement.bindText(2, character.name)
      statement.bindText(3, character.keptFields)
      statement.bindText(4, character.cardJson)
      statement.bindText(5, character.name)
      statement.bindLong(6, character.importedAt)
      statement.bindLong(7, character.importedAt)
      statement.step()
    }
  }

  private suspend fun tagsTextOf(database: GlorianaDatabase, table: String, id: Uuid): String =
    database.useReaderConnection { connection ->
      connection.usePrepared("SELECT tagsText FROM $table WHERE id = ?") { statement ->
        statement.bindBlob(1, id.toByteArray())
        check(statement.step()) { "Row $id missing in $table" }
        statement.getText(0)
      }
    }

  private companion object {
    const val CHAR_1 = "0192f6a0d4c37a1b8c2d3e4f5a6b9001"
    const val CHAR_2 = "0192f6a0d4c37a1b8c2d3e4f5a6b9002"
    const val CHAR_3 = "0192f6a0d4c37a1b8c2d3e4f5a6b9003"
    const val CHAR_4 = "0192f6a0d4c37a1b8c2d3e4f5a6b9004"
    const val CHAR_5 = "0192f6a0d4c37a1b8c2d3e4f5a6b9005"
    const val PERSONA = "0192f6a0d4c37a1b8c2d3e4f5a6b9006"
    const val LOREBOOK = "0192f6a0d4c37a1b8c2d3e4f5a6b9007"
    const val PRESET = "0192f6a0d4c37a1b8c2d3e4f5a6b9008"
  }
}
