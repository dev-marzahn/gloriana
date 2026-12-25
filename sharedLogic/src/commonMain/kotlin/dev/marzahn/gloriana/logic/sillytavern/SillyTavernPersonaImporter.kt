package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.personas.PersonaImport
import dev.marzahn.gloriana.logic.personas.PersonaImportResult
import kotlin.uuid.Uuid

internal class SillyTavernPersonaImporter(private val personas: PersonaImport) {
  suspend fun importAll(state: SillyTavernRunState, settings: SillyTavernSettings) {
    state.forEachUntilStorageFull(settings.personas, BulkItemKind.Persona, { null }) { _, persona ->
      importOne(state, persona)
    }
  }

  private suspend fun importOne(state: SillyTavernRunState, persona: SillyTavernPersona) {
    val avatarFile = state.layout.findAvatar(persona.avatarKey)
    when (val result = personas.importOrFind(persona.name, persona.description, avatarFile)) {
      is PersonaImportResult.Imported -> state.recordImported(persona, result.id, BulkImportedDetail.New)
      is PersonaImportResult.Updated -> state.recordImported(persona, result.id, BulkImportedDetail.Updated)
      is PersonaImportResult.AlreadyInLibrary -> {
        state.personaIdsByKey[matchKey(persona.name)] = result.id
        state.tracker.recordSkipped(path = null, persona.name, BulkItemKind.Persona, BulkSkipReason.AlreadyInLibrary)
      }
      PersonaImportResult.StorageFull ->
        state.fail(path = null, BulkItemKind.Persona, BulkFileFailure.StorageFull)
      PersonaImportResult.EmptyName, PersonaImportResult.Failed ->
        state.fail(path = null, BulkItemKind.Persona, BulkFileFailure.CouldNotSave)
    }
  }
}

private fun SillyTavernRunState.recordImported(persona: SillyTavernPersona, id: Uuid, detail: BulkImportedDetail) {
  personaIdsByKey[matchKey(persona.name)] = id
  tracker.recordImported(path = null, BulkImportedItem(persona.name, BulkItemKind.Persona, id, detail))
}
