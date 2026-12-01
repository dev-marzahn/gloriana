package dev.marzahn.gloriana.logic.lorebook

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class LorebookPlacesTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun lorebooksListNewestFirstWithWhereTheyAreAttached() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character(name = "Ada")
      val chat = library.chats.started(library.chats.newChat(ada))
      val older = library.created(lorebook(name = "Older").copy(id = madeAt(epochMillis = 2)))
      library.clock.epochMillis += 1
      val newer = library.created(lorebook(name = "Newer").copy(id = madeAt(epochMillis = 1)))
      library.repository.attach(older.id, AttachTarget.Character(ada.id))
      library.repository.attach(older.id, AttachTarget.Chat(chat.id))
      library.repository.attach(older.id, AttachTarget.Persona(chat.personaId))

      val listed = library.places.newestFirst().first()

      assertEquals(listOf(newer.id, older.id), listed.map { it.item.id })
      assertEquals(LorebookPlaces.Nowhere, listed[0].places)
      val places = listed[1].places
      assertEquals(listOf("Ada"), places.characters)
      assertEquals(1, places.personas.size)
      assertEquals(1, places.chats)
      assertEquals(places, library.places.of(older.id).first())
    }
  }

  @Test
  fun aCharacterExportsWithItsPickedLorebookElseTheOneItsFileBrought() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character(name = "Ada")
      val bo = library.chats.character(name = "Bo")
      val brought = library.created(lorebook(name = "Brought"))
      val picked = library.created(lorebook(name = "Picked"))
      library.cards.attachBroughtByFile(brought.id, ada.id)
      library.cards.attachBroughtByFile(brought.id, bo.id)
      library.repository.attach(picked.id, AttachTarget.Character(bo.id))
      library.cards.pick(picked.id, bo.id)

      assertEquals(listOf("Ada"), library.places.of(brought.id).first().exportedBy)
      assertEquals(listOf("Bo"), library.places.of(picked.id).first().exportedBy)
      assertEquals(listOf("Ada", "Bo"), library.places.of(brought.id).first().characters.sorted())
    }
  }

  @Test
  fun aCharacterWhoseCardPicksNoLorebookExportsNone() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character(name = "Ada")
      val brought = library.created(lorebook(name = "Brought"))
      library.cards.attachBroughtByFile(brought.id, ada.id)
      library.savedWithCharacter(ada.id, CharacterLorebookChanges(cardPick = CardPickChange.None))

      val places = library.places.of(brought.id).first()

      assertEquals(listOf("Ada"), places.characters)
      assertEquals(emptyList(), places.exportedBy)
    }
  }

  @Test
  fun aPersonaTheLorebookIsAttachedToNeverCountsAsExportingIt() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character(name = "Ada")
      val chat = library.chats.started(library.chats.newChat(ada))
      val brought = library.created(lorebook(name = "Brought"))
      val personaOnly = library.created(lorebook(name = "Persona only"))
      library.cards.attachBroughtByFile(brought.id, ada.id)
      library.repository.attach(brought.id, AttachTarget.Persona(chat.personaId))
      library.repository.attach(personaOnly.id, AttachTarget.Persona(chat.personaId))

      val broughtPlaces = library.places.of(brought.id).first()
      assertEquals(1, broughtPlaces.personas.size)
      assertEquals(listOf("Ada"), broughtPlaces.exportedBy)
      val personaOnlyPlaces = library.places.of(personaOnly.id).first()
      assertEquals(1, personaOnlyPlaces.personas.size)
      assertEquals(emptyList(), personaOnlyPlaces.exportedBy)
    }
  }
}

private const val UUID_V7_TIME_SHIFT = 16

private fun madeAt(epochMillis: Long): Uuid = Uuid.fromLongs(epochMillis shl UUID_V7_TIME_SHIFT, 0)
