package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceEntry
import dev.marzahn.gloriana.logic.bulkimport.bulkDetail
import dev.marzahn.gloriana.logic.bulkimport.toBulkFailure
import dev.marzahn.gloriana.logic.characters.CardFileRead
import dev.marzahn.gloriana.logic.characters.CardMatches
import dev.marzahn.gloriana.logic.characters.CardSaver
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.ImportDecision
import dev.marzahn.gloriana.logic.characters.ImportedCard
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.files.stripFileExtension
import dev.marzahn.gloriana.logic.personas.PersonaImport
import dev.marzahn.gloriana.logic.personas.PersonaImportResult
import kotlin.uuid.Uuid

internal class SillyTavernCharacterImporter(
  private val reader: SillyTavernReader,
  private val cardMatches: CardMatches,
  private val cardSaver: CardSaver,
) {
  suspend fun importAll(state: SillyTavernRunState, settings: SillyTavernSettings) {
    val entries = state.layout.characters
    state.forEachUntilStorageFull(entries, BulkItemKind.Character, { it.relativePath }) { index, entry ->
      readAndImport(state, entry, filesLeft = entries.size - index - 1, settings)
    }
  }

  private suspend fun readAndImport(
    state: SillyTavernRunState,
    entry: BulkSourceEntry,
    filesLeft: Int,
    settings: SillyTavernSettings,
  ) {
    val file = CharacterFile(entry.relativePath)
    when (val readResult = reader.card(entry)) {
      is CardFileRead.Failed -> {
        state.recordNotImportedCharacter(file.stem)
        state.fail(file.path, BulkItemKind.Character, readResult.reason.toBulkFailure())
      }
      is CardFileRead.Card -> {
        val extraTags = settings.characterTagNamesByFile[file.name].orEmpty()
        importOne(state, CharacterInFile(file, readResult.card, extraTags), filesLeft)
      }
    }
  }

  private suspend fun importOne(state: SillyTavernRunState, character: CharacterInFile, filesLeft: Int) {
    character.card.use { card ->
      val question = cardMatches.matchFor(card, character.file.name, filesLeft)
      val decision = state.duplicateResolver.resolve(question)
      if (decision == ImportDecision.LeaveOut) {
        state.recordLeftOut(character)
      } else {
        commitAndWrite(state, character, decision)
      }
    }
  }

  private suspend fun commitAndWrite(
    state: SillyTavernRunState,
    character: CharacterInFile,
    decision: ImportDecision,
  ) {
    val commitFailure = cardSaver.commitAssets(character.card)
    if (commitFailure != null) {
      state.recordFailed(character, commitFailure.toBulkFailure())
      return
    }
    when (val result = cardSaver.saveCommitted(character.card, decision, character.extraTags)) {
      is FileImportResult.Imported -> state.recordImported(character, result.id, result.bulkDetail())
      is FileImportResult.Updated -> state.recordImported(character, result.id, BulkImportedDetail.Updated)
      FileImportResult.LeftOut -> state.recordLeftOut(character)
      is FileImportResult.Failed -> state.recordFailed(character, result.reason.toBulkFailure())
    }
  }
}

private class CharacterFile(val path: String) {
  val name = path.substringAfterLast('/')
  val stem = stripFileExtension(name)
}

private class CharacterInFile(val file: CharacterFile, val card: ImportedCard, val extraTags: List<String>) {
  val name = card.parsed.fields.name.ifBlank { file.stem }
}

private fun SillyTavernRunState.recordImported(character: CharacterInFile, id: Uuid, detail: BulkImportedDetail) {
  recordImportedCharacter(character.file.stem, character.name, id)
  tracker.recordImported(character.file.path, BulkImportedItem(character.name, BulkItemKind.Character, id, detail))
}

private fun SillyTavernRunState.recordLeftOut(character: CharacterInFile) {
  recordNotImportedCharacter(character.file.stem, character.name)
  tracker.recordSkipped(
    character.file.path,
    character.name,
    BulkItemKind.Character,
    BulkSkipReason.DuplicateLeftOut,
  )
}

private fun SillyTavernRunState.recordFailed(character: CharacterInFile, failure: BulkFileFailure) {
  recordNotImportedCharacter(character.file.stem, character.name)
  fail(character.file.path, BulkItemKind.Character, failure)
}

internal suspend fun importPersonas(
  state: SillyTavernRunState,
  personas: PersonaImport,
  settings: SillyTavernSettings,
) {
  state.forEachUntilStorageFull(settings.personas, BulkItemKind.Persona, { null }) { _, persona ->
    importOnePersona(state, personas, persona)
  }
}

private suspend fun importOnePersona(
  state: SillyTavernRunState,
  personas: PersonaImport,
  persona: SillyTavernPersona,
) {
  val avatarFile = state.layout.findAvatar(persona.avatarKey)
  when (val result = personas.importOrFind(persona.name, persona.description, avatarFile)) {
    is PersonaImportResult.Imported -> {
      state.personaIdsByKey[matchKey(persona.name)] = result.id
      state.tracker.recordImported(
        path = null,
        BulkImportedItem(persona.name, BulkItemKind.Persona, result.id, BulkImportedDetail.New),
      )
    }
    is PersonaImportResult.Updated -> {
      state.personaIdsByKey[matchKey(persona.name)] = result.id
      state.tracker.recordImported(
        path = null,
        BulkImportedItem(persona.name, BulkItemKind.Persona, result.id, BulkImportedDetail.Updated),
      )
    }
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
