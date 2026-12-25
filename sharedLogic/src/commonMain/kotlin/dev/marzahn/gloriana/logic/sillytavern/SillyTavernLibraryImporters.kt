package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceEntry
import dev.marzahn.gloriana.logic.bulkimport.QueuedSamplerOffer
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.files.stripFileExtension
import dev.marzahn.gloriana.logic.importing.KeyedPresetSaveOutcome
import dev.marzahn.gloriana.logic.importing.KeyedSaveOutcome
import dev.marzahn.gloriana.logic.importing.LorebookDedupeKey
import dev.marzahn.gloriana.logic.importing.PresetDedupeKey
import dev.marzahn.gloriana.logic.importing.lorebookDedupeKey
import dev.marzahn.gloriana.logic.importing.presetDedupeKey
import dev.marzahn.gloriana.logic.importing.regexSetDedupeKey
import dev.marzahn.gloriana.logic.importing.saveKeyedLorebook
import dev.marzahn.gloriana.logic.importing.saveKeyedPresetRead
import dev.marzahn.gloriana.logic.importing.saveKeyedRegexSet
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.file.CharacterFileNames
import dev.marzahn.gloriana.logic.lorebook.file.LorebookFileRead
import dev.marzahn.gloriana.logic.lorebook.file.LorebookJson
import dev.marzahn.gloriana.logic.lorebook.file.fileNames
import dev.marzahn.gloriana.logic.presets.file.PresetFileRead
import dev.marzahn.gloriana.logic.presets.presetName
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import kotlin.uuid.Uuid

internal suspend fun importLorebooks(state: SillyTavernRunState, settings: SillyTavernSettings) {
  if (state.layout.worlds.isEmpty()) return
  val characterFileNames = state.stores.characterLookup.fileNames()
  val existingKeys = state.keyIndex.lorebookKeys()
  state.forEachUntilStorageFull(state.layout.worlds, BulkItemKind.Lorebook, { it.relativePath }) { _, entry ->
    importOneLorebook(state, entry, settings.tagNamesById, characterFileNames, existingKeys)
  }
}

private suspend fun importOneLorebook(
  state: SillyTavernRunState,
  entry: BulkSourceEntry,
  tagNamesById: Map<String, String>,
  characterFileNames: CharacterFileNames,
  existingKeys: MutableMap<LorebookDedupeKey, Uuid>,
) {
  val text = state.readTextOrFail(entry, BulkItemKind.Lorebook) ?: return
  val fallbackName = stripFileExtension(entry.relativePath.substringAfterLast('/'))
  when (val parsed = LorebookJson.read(text, fallbackName, state.stores.ids, characterFileNames)) {
    LorebookFileRead.Damaged ->
      state.fail(entry.relativePath, BulkItemKind.Lorebook, BulkFileFailure.Damaged(DamagedAs.Json))
    LorebookFileRead.NotALorebook ->
      state.fail(entry.relativePath, BulkItemKind.Lorebook, BulkFileFailure.NotSupported)
    is LorebookFileRead.Read -> saveLorebook(
      state = state,
      path = entry.relativePath,
      lorebook = applyTagFilterMapping(parsed.lorebook, tagNamesById),
      existingKeys = existingKeys,
    )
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
  path: String,
  lorebook: Lorebook,
  existingKeys: MutableMap<LorebookDedupeKey, Uuid>,
) = saveKeyedItem(
  state = state,
  path = path,
  item = KeyedItem(lorebook.name, BulkItemKind.Lorebook, lorebookDedupeKey(lorebook), BulkImportedDetail.New),
  existingKeys = existingKeys,
) {
  saveKeyedLorebook(state.stores.lorebooks, lorebook)
}

internal suspend fun importPresets(state: SillyTavernRunState) {
  if (state.layout.presets.isEmpty()) return
  val existingKeys = state.keyIndex.presetKeys()
  state.forEachUntilStorageFull(state.layout.presets, BulkItemKind.Preset, { it.relativePath }) { _, entry ->
    importOnePreset(state, entry, existingKeys)
  }
}

private suspend fun importOnePreset(
  state: SillyTavernRunState,
  entry: BulkSourceEntry,
  existingKeys: MutableMap<PresetDedupeKey, Uuid>,
) {
  val text = state.readTextOrFail(entry, BulkItemKind.Preset) ?: return
  val name = presetName(entry.relativePath.substringAfterLast('/'))
  when (val parsed = state.stores.presetReader.read(text)) {
    PresetFileRead.Damaged ->
      state.fail(entry.relativePath, BulkItemKind.Preset, BulkFileFailure.Damaged(DamagedAs.Json))
    PresetFileRead.NotAPreset ->
      state.fail(entry.relativePath, BulkItemKind.Preset, BulkFileFailure.NotSupported)
    is PresetFileRead.Read -> savePreset(state, entry.relativePath, name, parsed, existingKeys)
  }
}

private suspend fun savePreset(
  state: SillyTavernRunState,
  path: String,
  name: String,
  parsed: PresetFileRead.Read,
  existingKeys: MutableMap<PresetDedupeKey, Uuid>,
) {
  val dedupeKey = presetDedupeKey(name, parsed.content)
  if (dedupeKey in existingKeys) {
    state.tracker.recordSkipped(path, name, BulkItemKind.Preset, BulkSkipReason.AlreadyInLibrary)
    return
  }
  when (val saved = saveKeyedPresetRead(state.stores.presetImport, name, parsed)) {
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
    KeyedPresetSaveOutcome.StorageFull ->
      state.fail(path, BulkItemKind.Preset, BulkFileFailure.StorageFull)
    KeyedPresetSaveOutcome.CouldNotSave ->
      state.fail(path, BulkItemKind.Preset, BulkFileFailure.CouldNotSave)
  }
}

internal suspend fun importGlobalRegexSet(state: SillyTavernRunState, settings: SillyTavernSettings) {
  if (settings.regexScripts.isEmpty()) return
  state.forEachUntilStorageFull(listOf(settings.regexScripts), BulkItemKind.RegexSet, { null }) { _, scripts ->
    saveGlobalRegexSet(state, RegexSet(state.stores.ids.newId(), state.sourceName, scripts))
  }
}

private suspend fun saveGlobalRegexSet(state: SillyTavernRunState, set: RegexSet) = saveKeyedItem(
  state = state,
  path = null,
  item = KeyedItem(
    set.name,
    BulkItemKind.RegexSet,
    regexSetDedupeKey(set),
    BulkImportedDetail.RegexSet(set.scripts.size),
  ),
  existingKeys = state.keyIndex.regexSetKeys(),
) {
  saveKeyedRegexSet(state.stores.regexSets, set)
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
    KeyedSaveOutcome.StorageFull -> state.fail(path, item.kind, BulkFileFailure.StorageFull)
    KeyedSaveOutcome.CouldNotSave -> state.fail(path, item.kind, BulkFileFailure.CouldNotSave)
  }
}
