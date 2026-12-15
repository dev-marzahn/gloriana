package dev.marzahn.gloriana.logic.search

import androidx.paging.testing.asSnapshot
import androidx.room.useReaderConnection
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterSaveResult
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.PersonaSaveResult
import dev.marzahn.gloriana.logic.personas.PersonaSearch
import dev.marzahn.gloriana.logic.search.storage.toSearchPlan
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.uuid.Uuid

class NameSortKeySearchTest {
  @TempDir
  lateinit var tempDir: Path

  @Test
  fun nameSortUsesCompositeIndexWithoutTempBTree() = runTest {
    LorebookLibrary(tempDir.resolve("name-sort-plan")).use { library ->
      val nameSortPlans = listOf(
        CharacterSearchQuery(sort = CharacterSort.Name).toSearchPlan().pageQuery(limit = 40, offset = 0).sql,
        PersonaSearchQuery(sort = PersonaSort.Name).toSearchPlan().pageQuery(limit = 40, offset = 0).sql,
        LorebookSearchQuery(sort = LorebookSort.Name).toSearchPlan().pageQuery(limit = 40, offset = 0).sql,
      )
      library.database.useReaderConnection { connection ->
        for (sql in nameSortPlans) {
          val planDetails = connection.usePrepared("EXPLAIN QUERY PLAN $sql") { stmt ->
            stmt.bindLong(1, 40L)
            stmt.bindLong(2, 0L)
            buildList {
              while (stmt.step()) add(stmt.getText(3))
            }
          }
          assertFalse(
            planDetails.any { it.contains("TEMP B-TREE", ignoreCase = true) },
            "Expected indexed Name sort without temp B-tree for '$sql', got: $planDetails",
          )
        }
      }
    }
  }

  @Test
  fun renamingEachKindUpdatesNameSortOrder() = runTest {
    LorebookLibrary(tempDir.resolve("rename-sort")).use { library ->
      val search = LibrarySearch(library.database, library.database.searchDao())
      val personaSearch = PersonaSearch(search, library.database.personaDao())
      val seeded = seedAllKinds(library, listOf("Zed", "eve", "Éva"))

      assertAllOrders(
        search,
        personaSearch,
        items = listOf("Éva", "eve", "Zed"),
        personas = listOf("Éva", "eve", "User", "Zed"),
      )

      renameZedToAron(library, seeded)

      assertAllOrders(
        search,
        personaSearch,
        items = listOf("Áron", "Éva", "eve"),
        personas = listOf("Áron", "Éva", "eve", "User"),
      )
    }
  }

  private suspend fun seedAllKinds(library: LorebookLibrary, names: List<String>): SeededIds {
    val characters = mutableMapOf<String, Uuid>()
    val personas = mutableMapOf<String, Uuid>()
    val lorebooks = mutableMapOf<String, Uuid>()
    for (name in names) {
      val charId = UuidV7IdFactory.newId()
      val draft = CharacterDraft.New.copy(fields = CharacterDraft.New.fields.copy(name = name))
      assertIs<CharacterSaveResult.Saved>(library.chats.characters.saves.create(charId, draft))
      characters[name] = charId

      val personaId = UuidV7IdFactory.newId()
      assertIs<PersonaSaveResult.Saved>(
        library.chats.personas.repository.create(personaId, PersonaFields(name = name), folderId = null),
      )
      personas[name] = personaId

      val lorebookId = UuidV7IdFactory.newId()
      val book = Lorebook(id = lorebookId, name = name, global = false, entries = emptyList())
      assertIs<LorebookSaveResult.Saved>(library.repository.create(book, folderId = null))
      lorebooks[name] = lorebookId
    }
    return SeededIds(characters, personas, lorebooks)
  }

  private suspend fun renameZedToAron(library: LorebookLibrary, seeded: SeededIds) {
    val zedCharId = seeded.characters.getValue("Zed")
    val loadedChar = CharacterDraft.of(library.chats.characters.character(zedCharId))
    val renamedChar = loadedChar.copy(fields = loadedChar.fields.copy(name = "Áron"))
    assertIs<CharacterSaveResult.Saved>(library.chats.characters.saves.save(zedCharId, loadedChar, renamedChar))

    val zedPersonaId = seeded.personas.getValue("Zed")
    assertIs<PersonaSaveResult.Saved>(
      library.chats.personas.repository.update(zedPersonaId, PersonaFields(name = "Áron")),
    )

    val zedBook = Lorebook(id = seeded.lorebooks.getValue("Zed"), name = "Áron", global = false, entries = emptyList())
    assertIs<LorebookSaveResult.Saved>(library.repository.save(zedBook))
  }

  private suspend fun assertAllOrders(
    search: LibrarySearch,
    personaSearch: PersonaSearch,
    items: List<String>,
    personas: List<String>,
  ) {
    assertEquals(
      items,
      search.characters(CharacterSearchQuery(sort = CharacterSort.Name)).asSnapshot().map { it.name },
    )
    assertEquals(
      personas,
      personaSearch.personas(PersonaSearchQuery(sort = PersonaSort.Name)).asSnapshot().map { it.fields.name },
    )
    assertEquals(
      items,
      search.lorebooks(LorebookSearchQuery(sort = LorebookSort.Name)).asSnapshot().map { it.name },
    )
  }

  private data class SeededIds(
    val characters: Map<String, Uuid>,
    val personas: Map<String, Uuid>,
    val lorebooks: Map<String, Uuid>,
  )
}
