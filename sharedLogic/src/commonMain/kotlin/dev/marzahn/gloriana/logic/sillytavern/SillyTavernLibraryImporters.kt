package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.bulkimport.QueuedSamplerOffer
import dev.marzahn.gloriana.logic.bulkimport.toBulkFailure
import dev.marzahn.gloriana.logic.importing.KeyedLibrary
import dev.marzahn.gloriana.logic.importing.KeyedPresetSaveOutcome
import dev.marzahn.gloriana.logic.importing.KeyedSaveFailure
import dev.marzahn.gloriana.logic.importing.KeyedSaveOutcome
import dev.marzahn.gloriana.logic.importing.LorebookDedupeKey
import dev.marzahn.gloriana.logic.importing.PresetDedupeKey
import dev.marzahn.gloriana.logic.importing.lorebookDedupeKey
import dev.marzahn.gloriana.logic.importing.presetDedupeKey
import dev.marzahn.gloriana.logic.importing.regexSetDedupeKey
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.presets.file.PresetFileRead
import dev.marzahn.gloriana.logic.presets.presetName
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import kotlin.uuid.Uuid

internal suspend fun importLorebooks(
  state: SillyTavernRunState,
  reader: SillyTavernReader,
  library: KeyedLibrary,
  settings: SillyTavernSettings,
) {
  if (state.layout.worlds.isEmpty()) return
  val characterFileNames = reader.characterFileNames()
  val existingKeys = library.lorebookKeys()
  state.forEachRead(
    entries = state.layout.worlds,
    kind = BulkItemKind.Lorebook,
    read = { entry -> reader.lorebook(entry, characterFileNames) },
  ) { path, read ->
    saveLorebook(state, library, path, applyTagFilterMapping(read, settings.tagNamesById), existingKeys)
  }
}

private fun applyTagFilterMapping(lorebook: Lorebook, tagNamesById: Map<String, String>): Lorebook =
  lorebook.copy(
    entries = lorebook.entries.map { entry ->
      val filter = entry.fields.characterFilter
      if (filter.tags.isEmpty()) {
        entry
      } else {
        val mapped = filter.tags.mapNotNull(tagNamesById::get)
        val emptied = filter.emptied || (!filter.exclude && filter.characterIds.isEmpty() && mapped.isEmpty())
        entry.copy(fields = entry.fields.copy(characterFilter = filter.copy(tags = mapped, emptied = emptied)))
      }
    },
  )

private suspend fun saveLorebook(
  state: SillyTavernRunState,
  library: KeyedLibrary,
  path: String,
  lorebook: Lorebook,
  existingKeys: MutableMap<LorebookDedupeKey, Uuid>,
) = saveKeyedItem(
  state = state,
  path = path,
  item = KeyedItem(lorebook.name, BulkItemKind.Lorebook, lorebookDedupeKey(lorebook), BulkImportedDetail.New),
  existingKeys = existingKeys,
) {
  library.saveLorebook(lorebook)
}

internal suspend fun importPresets(state: SillyTavernRunState, reader: SillyTavernReader, library: KeyedLibrary) {
  if (state.layout.presets.isEmpty()) return
  val existingKeys = library.presetKeys()
  state.forEachRead(state.layout.presets, BulkItemKind.Preset, { reader.preset(it) }) { path, read ->
    savePreset(state, library, path, read, existingKeys)
  }
}

private suspend fun savePreset(
  state: SillyTavernRunState,
  library: KeyedLibrary,
  path: String,
  parsed: PresetFileRead.Read,
  existingKeys: MutableMap<PresetDedupeKey, Uuid>,
) {
  val name = presetName(path.substringAfterLast('/'))
  val dedupeKey = presetDedupeKey(name, parsed.content)
  if (dedupeKey in existingKeys) {
    state.tracker.recordSkipped(path, name, BulkItemKind.Preset, BulkSkipReason.AlreadyInLibrary)
    return
  }
  when (val saved = library.savePresetFile(name, parsed)) {
    is KeyedPresetSaveOutcome.Saved -> {
      existingKeys[dedupeKey] = saved.id
      val hasSamplers = !saved.samplers.isEmpty
      val offer = if (hasSamplers) QueuedSamplerOffer(saved.id, name, saved.samplers) else null
      state.tracker.recordImported(
        path = path,
        item = BulkImportedItem(
          name = name,
          kind = BulkItemKind.Preset,
          id = saved.id,
          detail = BulkImportedDetail.Preset(saved.credentialsSkipped, hasSamplers),
        ),
        samplerOffer = offer,
      )
    }
    is KeyedSaveFailure -> state.fail(path, BulkItemKind.Preset, saved.toBulkFailure())
  }
}

internal suspend fun importGlobalRegexSet(
  state: SillyTavernRunState,
  reader: SillyTavernReader,
  library: KeyedLibrary,
  settings: SillyTavernSettings,
) {
  if (settings.regexScripts.isEmpty()) return
  if (state.storageFull) {
    state.fail(path = null, BulkItemKind.RegexSet, BulkFileFailure.StorageFull)
  } else {
    saveGlobalRegexSet(state, library, reader.globalRegexSet(settings, state.sourceName))
  }
}

private suspend fun saveGlobalRegexSet(
  state: SillyTavernRunState,
  library: KeyedLibrary,
  set: RegexSet,
) = saveKeyedItem(
  state = state,
  path = null,
  item = KeyedItem(
    set.name,
    BulkItemKind.RegexSet,
    regexSetDedupeKey(set),
    BulkImportedDetail.RegexSet(set.scripts.size),
  ),
  existingKeys = library.regexSetKeys(),
) {
  library.saveRegexSet(set)
}

private class KeyedItem<K>(
  val name: String,
  val kind: BulkItemKind,
  val dedupeKey: K,
  private val detail: BulkImportedDetail,
) {
  fun imported(id: Uuid) = BulkImportedItem(name, kind, id, detail)
}

private suspend fun <K> saveKeyedItem(
  state: SillyTavernRunState,
  path: String?,
  item: KeyedItem<K>,
  existingKeys: MutableMap<K, Uuid>,
  save: suspend () -> KeyedSaveOutcome,
) {
  if (item.dedupeKey in existingKeys) {
    state.tracker.recordSkipped(path, item.name, item.kind, BulkSkipReason.AlreadyInLibrary)
    return
  }
  when (val saved = save()) {
    is KeyedSaveOutcome.Saved -> {
      existingKeys[item.dedupeKey] = saved.id
      state.tracker.recordImported(path, item.imported(saved.id))
    }
    is KeyedSaveFailure -> state.fail(path, item.kind, saved.toBulkFailure())
  }
}
