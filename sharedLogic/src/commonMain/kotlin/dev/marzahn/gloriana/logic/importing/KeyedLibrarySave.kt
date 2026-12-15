package dev.marzahn.gloriana.logic.importing

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetImport
import dev.marzahn.gloriana.logic.presets.PresetImportFailure
import dev.marzahn.gloriana.logic.presets.PresetImportResult
import dev.marzahn.gloriana.logic.presets.PresetSamplers
import dev.marzahn.gloriana.logic.presets.file.PresetFileRead
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import kotlin.uuid.Uuid

internal sealed interface KeyedSaveOutcome {
  data class Saved(val id: Uuid) : KeyedSaveOutcome

  data object StorageFull : KeyedSaveOutcome

  data object CouldNotSave : KeyedSaveOutcome
}

internal sealed interface KeyedPresetSaveOutcome {
  data class Saved(
    val id: Uuid,
    val credentialsSkipped: Boolean,
    val samplers: PresetSamplers,
  ) : KeyedPresetSaveOutcome

  data object StorageFull : KeyedPresetSaveOutcome

  data object CouldNotSave : KeyedPresetSaveOutcome
}

internal suspend fun saveKeyedLorebook(lorebooks: LorebookRepository, lorebook: Lorebook): KeyedSaveOutcome =
  when (val saved = lorebooks.create(lorebook, folderId = null)) {
    is LorebookSaveResult.Saved -> KeyedSaveOutcome.Saved(saved.id)
    LorebookSaveResult.StorageFull -> KeyedSaveOutcome.StorageFull
    else -> KeyedSaveOutcome.CouldNotSave
  }

internal suspend fun saveKeyedPresetContent(
  presetImport: PresetImport,
  name: String,
  content: PresetContent,
): KeyedSaveOutcome = when (val saved = presetImport.importContent(name, content)) {
  is PresetImportResult.Imported -> KeyedSaveOutcome.Saved(saved.id)
  is PresetImportResult.Failed -> if (saved.reason == PresetImportFailure.StorageFull) {
    KeyedSaveOutcome.StorageFull
  } else {
    KeyedSaveOutcome.CouldNotSave
  }
}

internal suspend fun saveKeyedPresetRead(
  presetImport: PresetImport,
  name: String,
  read: PresetFileRead.Read,
): KeyedPresetSaveOutcome = when (val saved = presetImport.importRead(name, read)) {
  is PresetImportResult.Imported -> KeyedPresetSaveOutcome.Saved(saved.id, saved.credentialsSkipped, saved.samplers)
  is PresetImportResult.Failed -> if (saved.reason == PresetImportFailure.StorageFull) {
    KeyedPresetSaveOutcome.StorageFull
  } else {
    KeyedPresetSaveOutcome.CouldNotSave
  }
}

internal suspend fun saveKeyedRegexSet(regexSets: RegexSetRepository, set: RegexSet): KeyedSaveOutcome =
  failingAs({ error ->
    if (error.isStorageFull()) KeyedSaveOutcome.StorageFull else KeyedSaveOutcome.CouldNotSave
  }) {
    regexSets.save(set)
    KeyedSaveOutcome.Saved(set.id)
  }
