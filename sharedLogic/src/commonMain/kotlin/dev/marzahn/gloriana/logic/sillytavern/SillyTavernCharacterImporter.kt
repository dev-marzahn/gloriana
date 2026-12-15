package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceEntry
import dev.marzahn.gloriana.logic.bulkimport.toBulkFailure
import dev.marzahn.gloriana.logic.characters.CardFileRead
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.ImportDecision
import dev.marzahn.gloriana.logic.characters.ImportedCard
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.files.stripFileExtension
import dev.marzahn.gloriana.logic.personas.PersonaImportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

internal suspend fun importCharacters(state: SillyTavernRunState, settings: SillyTavernSettings) {
  val total = state.layout.characters.size
  state.forEachUntilStorageFull(state.layout.characters, BulkItemKind.Character, { it.relativePath }) { index, entry ->
    readAndImportCharacter(state, entry, filesLeft = total - index - 1, settings)
  }
}

private suspend fun readAndImportCharacter(
  state: SillyTavernRunState,
  entry: BulkSourceEntry,
  filesLeft: Int,
  settings: SillyTavernSettings,
) {
  val fileName = entry.relativePath.substringAfterLast('/')
  val fileStem = stripFileExtension(fileName)
  when (val readResult = withContext(Dispatchers.IO) { state.stores.cardReader.read(entry.file) }) {
    is CardFileRead.Failed -> {
      state.recordNotImportedCharacter(fileStem)
      state.fail(entry.relativePath, BulkItemKind.Character, readResult.reason.toBulkFailure())
    }
    is CardFileRead.Card -> importOneCharacter(
      state = state,
      entry = entry,
      fileName = fileName,
      fileStem = fileStem,
      card = readResult.card,
      filesLeft = filesLeft,
      extraTags = settings.characterTagNamesByFile[fileName].orEmpty(),
    )
  }
}

private suspend fun importOneCharacter(
  state: SillyTavernRunState,
  entry: BulkSourceEntry,
  fileName: String,
  fileStem: String,
  card: ImportedCard,
  filesLeft: Int,
  extraTags: List<String>,
) {
  val cardName = card.parsed.fields.name.ifBlank { fileStem }
  try {
    val question = state.stores.characters.matchFor(card, fileName, filesLeft)
    val decision = state.duplicateResolver.resolve(question)
    if (decision == ImportDecision.LeaveOut) {
      state.recordNotImportedCharacter(fileStem, cardName)
      state.tracker.recordSkipped(entry.relativePath, cardName, BulkItemKind.Character, BulkSkipReason.DuplicateLeftOut)
    } else {
      commitAndWriteCharacter(state, entry, fileStem, cardName, card, decision, extraTags)
    }
  } finally {
    card.close()
  }
}

private suspend fun commitAndWriteCharacter(
  state: SillyTavernRunState,
  entry: BulkSourceEntry,
  fileStem: String,
  cardName: String,
  card: ImportedCard,
  decision: ImportDecision,
  extraTags: List<String>,
) {
  val commitFailure = withContext(Dispatchers.IO) { state.stores.characters.commitCardAssets(card) }
  if (commitFailure != null) {
    state.recordNotImportedCharacter(fileStem, cardName)
    state.fail(entry.relativePath, BulkItemKind.Character, commitFailure.toBulkFailure())
    return
  }
  when (val result = state.stores.characters.writeCommittedCard(card, decision, extraTags)) {
    is FileImportResult.Imported -> {
      state.recordImportedCharacter(fileStem, cardName, result.id)
      val detail = if (result.copied) BulkImportedDetail.Copied else BulkImportedDetail.New
      state.tracker.recordImported(
        entry.relativePath,
        BulkImportedItem(cardName, BulkItemKind.Character, result.id, detail),
      )
    }
    is FileImportResult.Updated -> {
      state.recordImportedCharacter(fileStem, cardName, result.id)
      state.tracker.recordImported(
        entry.relativePath,
        BulkImportedItem(cardName, BulkItemKind.Character, result.id, BulkImportedDetail.Updated),
      )
    }
    FileImportResult.LeftOut -> {
      state.recordNotImportedCharacter(fileStem, cardName)
      state.tracker.recordSkipped(entry.relativePath, cardName, BulkItemKind.Character, BulkSkipReason.DuplicateLeftOut)
    }
    is FileImportResult.Failed -> {
      state.recordNotImportedCharacter(fileStem, cardName)
      state.fail(entry.relativePath, BulkItemKind.Character, result.reason.toBulkFailure())
    }
  }
}

internal suspend fun importPersonas(state: SillyTavernRunState, settings: SillyTavernSettings) {
  state.forEachUntilStorageFull(settings.personas, BulkItemKind.Persona, { null }) { _, persona ->
    importOnePersona(state, persona)
  }
}

private suspend fun importOnePersona(state: SillyTavernRunState, persona: SillyTavernPersona) {
  val avatarFile = state.layout.findAvatar(persona.avatarKey)
  when (val result = state.stores.personas.importOrFind(persona.name, persona.description, avatarFile)) {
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
