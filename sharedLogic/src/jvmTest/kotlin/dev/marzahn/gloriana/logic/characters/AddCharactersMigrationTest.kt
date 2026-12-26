package dev.marzahn.gloriana.logic.characters

import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.characters.storage.CharacterChildRows
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.characters.storage.KeptLorebookRows
import dev.marzahn.gloriana.logic.characters.storage.stored
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.cardLorebookStore
import dev.marzahn.gloriana.logic.personas.PersonaLibrary
import dev.marzahn.gloriana.logic.storage.MigrationHarness
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.tagLinkStore
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

class AddCharactersMigrationTest {
  @TempDir
  lateinit var dataDirectory: Path

  @Test
  fun aVersionOneLibraryKeepsItsRowsAndStoresCharactersAfterTheMigration() = runTest {
    val harness = MigrationHarness(dataDirectory)
    harness.createAt(version = 1) { connection ->
      connection.execSQL(
        "INSERT INTO tombstones (entityType, rowKey, deletedAt, updatedAt) " +
          "VALUES ('chats', x'0192f6a0d4c37a1b8c2d3e4f5a6b7c8d', 100, 101)",
      )
    }
    val content = ImportedCard.JsonOnly(
      parsed = parsedCard(),
      assets = listOf(CharacterAsset("background", "sky", "png", AssetSource.Uri("https://example.com/sky.png"))),
    ).newCharacter()

    val (tombstones, stored) = harness.migrateToLatest { database ->
      val clock = UpdatedAtClock(TestClock(epochMillis = 1_000))
      val tombstones = Tombstones(database, clock)
      val personas = PersonaLibrary(dataDirectory, database).lookup
      val cardLorebooks = database.cardLorebookStore(clock, Faults.None, personas)
      val tagStore = database.tagLinkStore(clock)
      val writes = CharacterWrites(
        database,
        CharacterChildRows(database.characterChildDao(), UuidV7IdFactory, tombstones, tagStore, cardLorebooks),
        KeptLorebookRows(database.characterDao(), clock, cardLorebooks),
        UuidV7IdFactory,
        clock,
        Faults.None,
      )
      val id = writes.insert(content)
      val storedTags = tagStore.tagNamesOf(LibraryItemKind.Character, id)
      database.tombstoneDao().all().map { it.rowKey } to database.characterDao().rows(id)?.stored(storedTags)
    }

    val character = assertIs<StoredCharacter.Readable>(stored).character
    assertEquals(listOf(RowKey.Row(Uuid.parse("0192f6a0-d4c3-7a1b-8c2d-3e4f5a6b7c8d"))), tombstones)
    assertEquals(content.row.fields, character.fields)
    assertEquals(content.assets, character.assets)
  }

  private fun parsedCard() = dev.marzahn.gloriana.logic.characters.card.CardJsonReader.read(
    """{"spec": "chara_card_v3", "data": {"name": "Wren", "alternate_greetings": ["Hello"],
      "extensions": {"depth_prompt": {"prompt": "note", "depth": 2, "role": "user"}}}}""",
  ).let { (it as dev.marzahn.gloriana.logic.characters.card.CardJsonRead.Card).card }
}
