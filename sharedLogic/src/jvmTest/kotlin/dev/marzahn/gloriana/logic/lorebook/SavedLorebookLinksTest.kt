package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentsEntityType
import dev.marzahn.gloriana.logic.personas.PersonaSaveResult
import dev.marzahn.gloriana.logic.personas.wren
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SavedLorebookLinksTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aNewPersonaIsSavedWithTheLorebooksAttachedOnItsPage() = runTest {
    LorebookLibrary(directory).use { library ->
      val harbor = library.created()
      val id = UuidV7IdFactory.newId()

      val attaching = AttachChanges(attached = setOf(harbor.id))
      val saved = library.chats.personas.repository.create(id, wren(), folderId = null, lorebooks = attaching)

      assertIs<PersonaSaveResult.Saved>(saved)
      assertEquals(listOf(harbor.id), library.attachedIds(AttachTarget.Persona(id)))
    }
  }

  @Test
  fun aPersonasSaveDetachesAndAttachesTogether() = runTest {
    LorebookLibrary(directory).use { library ->
      val persona = library.chats.personas.created(wren())
      val harbor = library.created(lorebook(name = "Harbor"))
      val tides = library.created(lorebook(name = "Tides"))
      library.repository.attach(harbor.id, AttachTarget.Persona(persona.id))

      library.chats.personas.repository.update(
        persona.id,
        persona.fields,
        AttachChanges(attached = setOf(tides.id), detached = setOf(harbor.id)),
      )

      assertEquals(listOf(tides.id), library.attachedIds(AttachTarget.Persona(persona.id)))
      assertEquals(
        listOf(RowKey.JoinRow(harbor.id, persona.id)),
        library.tombstoneKeys(LorebookAttachmentsEntityType),
      )
    }
  }

  @Test
  fun aLorebookDeletedBeforeTheSaveIsNotAttachedAndTheRestIsSaved() = runTest {
    LorebookLibrary(directory).use { library ->
      val persona = library.chats.personas.created(wren())
      val harbor = library.created(lorebook(name = "Harbor"))
      val tides = library.created(lorebook(name = "Tides"))
      library.repository.delete(harbor.id)

      val saved = library.chats.personas.repository.update(
        persona.id,
        persona.fields.copy(description = "Keeps the light"),
        AttachChanges(attached = setOf(harbor.id, tides.id)),
      )

      assertIs<PersonaSaveResult.Saved>(saved)
      assertEquals(listOf(tides.id), library.attachedIds(AttachTarget.Persona(persona.id)))
      val stored = library.chats.personas.repository.persona(persona.id).first()
      assertEquals("Keeps the light", stored?.fields?.description)
    }
  }
}
