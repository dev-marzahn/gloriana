package dev.marzahn.gloriana.logic.storage

import androidx.paging.testing.asSnapshot
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.personas.PersonaSearch
import dev.marzahn.gloriana.logic.search.CharacterSearchQuery
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.logic.search.LibrarySearch
import dev.marzahn.gloriana.logic.search.LorebookSearchQuery
import dev.marzahn.gloriana.logic.search.PersonaSearchQuery
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.storage.TagWrites
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class AddSearchFtsMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun migrationIndexesExistingRowsAndKeepsFtsInSyncOnWrites() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 20, ::seedVersionTwenty)

    harness.migrateToLatest { database ->
      val search = LibrarySearch(database, database.searchDao())
      val personaSearch = PersonaSearch(search, database.personaDao())
      val clock = UpdatedAtClock(TestClock(epochMillis = 10_000))
      val tables = database.libraryItemTables()
      val tombstones = Tombstones(database, clock)
      val tagWrites = TagWrites(database, database.tagDao(), tables, UuidV7IdFactory, clock, tombstones)
      val tags = TagRepository(database.tagDao(), tagWrites)

      val charId = Uuid.parseHex(CHAR_ID)
      val personaId = Uuid.parseHex(PERSONA_ID)
      val lorebookId = Uuid.parseHex(LOREBOOK_ID)

      assertEquals(
        listOf("Élodie Marais"),
        search.characters(CharacterSearchQuery(text = "Elodie cafe")).asSnapshot().map { it.name },
      )
      assertEquals(
        listOf("Élodie Marais"),
        search.characters(CharacterSearchQuery(text = "harbor")).asSnapshot().map { it.name },
      )
      assertEquals(
        listOf(personaId),
        personaSearch.personas(PersonaSearchQuery(text = "surveyor")).asSnapshot().map { it.id },
      )
      assertEquals(
        listOf("Caldera Wind Charts"),
        search.lorebooks(LorebookSearchQuery(text = "aviation")).asSnapshot().map { it.name },
      )

      assertEquals(
        listOf("Élodie Marais", "Zed"),
        search.characters(CharacterSearchQuery(sort = CharacterSort.Name)).asSnapshot().map { it.name },
      )

      tags.replaceTagNames(LibraryItemKind.Character, charId, listOf("clockwork"))
      assertEquals(
        listOf("Élodie Marais"),
        search.characters(CharacterSearchQuery(text = "clockwork")).asSnapshot().map { it.name },
      )
      assertEquals(
        emptyList(),
        search.characters(CharacterSearchQuery(text = "harbor")).asSnapshot().map { it.name },
      )

      database.characterDao().delete(charId)
      assertEquals(
        emptyList(),
        search.characters(CharacterSearchQuery(text = "Elodie")).asSnapshot().map { it.name },
      )
      assertEquals(
        listOf(personaId),
        personaSearch.personas(PersonaSearchQuery(text = "Avery")).asSnapshot().map { it.id },
      )
      assertEquals(
        listOf(lorebookId),
        search.lorebooks(LorebookSearchQuery(text = "Caldera")).asSnapshot().map { it.id },
      )
    }
  }

  private fun seedVersionTwenty(connection: SQLiteConnection) {
    connection.execSQL(
      "INSERT INTO characters (id, name, nickname, description, personality, scenario, firstMessage, " +
        "exampleMessages, creator, characterVersion, creatorNotes, systemPrompt, postHistoryInstructions, " +
        "avatarHash, keptFields, cardJson, nameKey, creatorKey, importedAt, updatedAt, cardLorebookNone, " +
        "note_text, note_depth, note_role, pronoun_subject, pronoun_objective, pronoun_possessive, " +
        "pronoun_possessivePronoun, pronoun_reflexive, folderId, favourite, tagsText) VALUES (" +
        "X'$CHAR_ID', 'Élodie Marais', '', 'A café violinist restoring antique metronomes.', '', '', '', '', " +
        "'atelier-claire', '1.0', 'Diacritic folding check.', '', '', NULL, '{}', '{}', 'élodie marais', " +
        "'atelier-claire', 100, 100, 0, '', 4, 'system', NULL, NULL, NULL, NULL, NULL, NULL, 1, 'harbor music'), (" +
        "X'$ZED_ID', 'Zed', '', 'Order check.', '', '', '', '', " +
        "'author', '1.0', '', '', '', NULL, '{}', '{}', 'zed', " +
        "'author', 90, 90, 0, '', 4, 'system', NULL, NULL, NULL, NULL, NULL, NULL, 0, '')",
    )
    connection.execSQL(
      "INSERT INTO personas (id, name, description, personaLabel, personaNote, pronoun_subject, " +
        "pronoun_objective, pronoun_possessive, pronoun_possessivePronoun, pronoun_reflexive, " +
        "avatarHash, position, updatedAt, folderId, favourite, tagsText) VALUES (" +
        "X'$PERSONA_ID', 'Avery Lind', 'Field surveyor with brass level.', 'Surveyor', 'Notes', " +
        "NULL, NULL, NULL, NULL, NULL, NULL, 1, 100, NULL, 1, 'fieldwork')",
    )
    connection.execSQL(
      "INSERT INTO lorebooks (id, name, global, extra, createdAt, updatedAt, folderId, favourite, tagsText) " +
        "VALUES (X'$LOREBOOK_ID', 'Caldera Wind Charts', 0, '{}', 100, 100, NULL, 1, 'aviation expedition')",
    )
  }

  private companion object {
    const val CHAR_ID = "01900000000070008000000000000101"
    const val ZED_ID = "01900000000070008000000000000102"
    const val PERSONA_ID = "01900000000070008000000000000201"
    const val LOREBOOK_ID = "01900000000070008000000000000301"
  }
}
