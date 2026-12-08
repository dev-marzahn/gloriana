package dev.marzahn.gloriana.logic.personas

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.lorebook.AttachChanges
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.personas.storage.PersonaDao
import dev.marzahn.gloriana.logic.personas.storage.PersonaWrites
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

internal sealed interface PersonaImportResult {
  data class Imported(val id: Uuid) : PersonaImportResult

  data class AlreadyInLibrary(val id: Uuid) : PersonaImportResult

  data object EmptyName : PersonaImportResult

  data object StorageFull : PersonaImportResult

  data object Failed : PersonaImportResult
}

internal class PersonaImport(
  private val dao: PersonaDao,
  private val writes: PersonaWrites,
  private val lorebookLinks: LorebookLinkSaves,
  private val ids: IdFactory,
) {
  suspend fun importOrFind(name: String, description: String): PersonaImportResult {
    val trimmed = name.trim()
    val existing = if (trimmed.isEmpty()) {
      null
    } else {
      dao.observeAll().first().firstOrNull {
        it.persona.fields.name == trimmed && it.persona.fields.description == description
      }
    }
    return when {
      trimmed.isEmpty() -> PersonaImportResult.EmptyName
      existing != null -> PersonaImportResult.AlreadyInLibrary(existing.persona.id)
      else -> insertPersona(trimmed, description)
    }
  }

  private suspend fun insertPersona(name: String, description: String): PersonaImportResult {
    val fields = PersonaFields(name = name, description = description)
    return failingAs(::saveFailure) {
      when (val saved = writes.insert(ids.newId(), fields, lorebookLinks.ofPersona(AttachChanges.None))) {
        is PersonaSaveResult.Saved -> PersonaImportResult.Imported(saved.id)
        PersonaSaveResult.EmptyName -> PersonaImportResult.EmptyName
        PersonaSaveResult.StorageFull -> PersonaImportResult.StorageFull
        PersonaSaveResult.Gone, PersonaSaveResult.Failed -> PersonaImportResult.Failed
      }
    }
  }

  private fun saveFailure(error: Exception): PersonaImportResult =
    if (error.isStorageFull()) PersonaImportResult.StorageFull else PersonaImportResult.Failed
}
