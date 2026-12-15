package dev.marzahn.gloriana.logic.favourites

import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.ImporterCorpus
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.storage.PersonaWrites
import dev.marzahn.gloriana.logic.storage.SaveStep
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.lorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.tagLinkStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FavouriteRepositoryTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var library: CharacterLibrary
  private lateinit var personaWrites: PersonaWrites
  private lateinit var lorebookWrites: LorebookWrites

  @BeforeEach
  fun open() {
    library = CharacterLibrary(directory)
    val db = library.database
    val tombstones = Tombstones(db, library.updatedAt)
    val tagStore = db.tagLinkStore(library.updatedAt)
    personaWrites = PersonaWrites(
      db,
      db.personaDao(),
      UuidV7IdFactory,
      library.updatedAt,
      tombstones,
      db.lorebookLinkRemoval(library.updatedAt),
      Faults.None,
      tagStore,
    )
    lorebookWrites = LorebookWrites(
      db,
      db.lorebookDao(),
      db.lorebookAttachmentDao(),
      db.lorebookTimedStateDao(),
      library.updatedAt,
      Faults.None,
      tagStore,
    )
  }

  @AfterEach
  fun close() = library.close()

  @Test
  fun setAndToggleFavouritesForCharactersPersonasAndLorebooks() = runTest {
    val character = library.importedCharacter(ImporterCorpus.ccv3Json)
    val personaId = UuidV7IdFactory.newId()
    personaWrites.insert(personaId, PersonaFields(name = "Aria"), SaveStep.None, folderId = null)
    val lorebookId = UuidV7IdFactory.newId()
    lorebookWrites.insert(
      Lorebook(lorebookId, name = "Atlas", global = false, entries = emptyList()),
      folderId = null,
    )

    assertFalse(library.favourites.setFavourite(FavouriteKind.Character, UuidV7IdFactory.newId(), true))
    assertEquals(FavouriteToggleResult.Gone, library.favourites.toggle(FavouriteKind.Persona, UuidV7IdFactory.newId()))

    assertFalse(library.favourites.isFavourite(FavouriteKind.Character, character.id).first())
    assertTrue(library.favourites.setFavourite(FavouriteKind.Character, character.id, true))
    assertTrue(library.favourites.isFavourite(FavouriteKind.Character, character.id).first())
    assertEquals(setOf(character.id), library.favourites.favouriteIds(FavouriteKind.Character).first())

    assertEquals(FavouriteToggleResult.Updated(true), library.favourites.toggle(FavouriteKind.Persona, personaId))
    assertEquals(setOf(personaId), library.favourites.favouriteIds(FavouriteKind.Persona).first())
    assertEquals(FavouriteToggleResult.Updated(false), library.favourites.toggle(FavouriteKind.Persona, personaId))
    assertEquals(emptySet(), library.favourites.favouriteIds(FavouriteKind.Persona).first())

    assertEquals(FavouriteToggleResult.Updated(true), library.favourites.toggle(FavouriteKind.Lorebook, lorebookId))
    assertTrue(library.favourites.isFavourite(FavouriteKind.Lorebook, lorebookId).first())
    assertEquals(setOf(lorebookId), library.favourites.favouriteIds(FavouriteKind.Lorebook).first())
  }
}
