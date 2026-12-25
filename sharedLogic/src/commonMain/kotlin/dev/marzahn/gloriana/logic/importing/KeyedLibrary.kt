package dev.marzahn.gloriana.logic.importing

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.lorebook.AttachResult
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetImport
import dev.marzahn.gloriana.logic.presets.PresetImportFailure
import dev.marzahn.gloriana.logic.presets.PresetImportResult
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSamplers
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.presets.file.PresetFileRead
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import kotlinx.coroutines.flow.first
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import kotlin.uuid.Uuid

internal val keyedLibraryModule = module {
  singleOf(::KeyedLibrary)
}

internal sealed interface KeyedSaveOutcome {
  data class Saved(val id: Uuid) : KeyedSaveOutcome
}

internal sealed interface KeyedPresetSaveOutcome {
  data class Saved(
    val id: Uuid,
    val credentialsSkipped: Boolean,
    val samplers: PresetSamplers,
  ) : KeyedPresetSaveOutcome
}

internal sealed interface KeyedSaveFailure : KeyedSaveOutcome, KeyedPresetSaveOutcome {
  data object StorageFull : KeyedSaveFailure

  data object CouldNotSave : KeyedSaveFailure
}

internal class KeyedLibrary(
  private val lorebooks: LorebookRepository,
  private val presets: PresetRepository,
  private val presetImport: PresetImport,
  private val regexSets: RegexSetRepository,
) {
  suspend fun lorebookKeys(): MutableMap<LorebookDedupeKey, Uuid> {
    val map = mutableMapOf<LorebookDedupeKey, Uuid>()
    for (item in lorebooks.lorebooks().first()) {
      val full = lorebooks.lorebook(item.id).first() ?: continue
      map[lorebookDedupeKey(full)] = full.id
    }
    return map
  }

  suspend fun presetKeys(): MutableMap<PresetDedupeKey, Uuid> {
    val map = mutableMapOf<PresetDedupeKey, Uuid>()
    for (summary in presets.presets().first()) {
      val stored = presets.preset(summary.id).first() as? StoredPreset.Readable ?: continue
      map[presetDedupeKey(stored.preset.name, stored.preset.content)] = stored.preset.id
    }
    return map
  }

  suspend fun regexSetKeys(): MutableMap<RegexSetDedupeKey, Uuid> =
    regexSets.all().associateTo(mutableMapOf()) { set -> regexSetDedupeKey(set) to set.id }

  suspend fun saveLorebook(lorebook: Lorebook): KeyedSaveOutcome =
    when (val saved = lorebooks.create(lorebook, folderId = null)) {
      is LorebookSaveResult.Saved -> KeyedSaveOutcome.Saved(saved.id)
      LorebookSaveResult.StorageFull -> KeyedSaveFailure.StorageFull
      else -> KeyedSaveFailure.CouldNotSave
    }

  suspend fun attachLorebook(lorebookId: Uuid, characterId: Uuid): AttachResult =
    lorebooks.attach(lorebookId, AttachTarget.Character(characterId))

  suspend fun savePresetContent(name: String, content: PresetContent): KeyedSaveOutcome =
    when (val saved = presetImport.importContent(name, content)) {
      is PresetImportResult.Imported -> KeyedSaveOutcome.Saved(saved.id)
      is PresetImportResult.Failed -> saved.reason.toSaveFailure()
    }

  suspend fun savePresetFile(name: String, read: PresetFileRead.Read): KeyedPresetSaveOutcome =
    when (val saved = presetImport.importRead(name, read)) {
      is PresetImportResult.Imported ->
        KeyedPresetSaveOutcome.Saved(saved.id, saved.credentialsSkipped, saved.samplers)
      is PresetImportResult.Failed -> saved.reason.toSaveFailure()
    }

  suspend fun saveRegexSet(set: RegexSet): KeyedSaveOutcome =
    failingAs(KeyedSaveFailure.CouldNotSave, storageFull = KeyedSaveFailure.StorageFull) {
      regexSets.save(set)
      KeyedSaveOutcome.Saved(set.id)
    }
}

private fun PresetImportFailure.toSaveFailure(): KeyedSaveFailure =
  if (this == PresetImportFailure.StorageFull) KeyedSaveFailure.StorageFull else KeyedSaveFailure.CouldNotSave
