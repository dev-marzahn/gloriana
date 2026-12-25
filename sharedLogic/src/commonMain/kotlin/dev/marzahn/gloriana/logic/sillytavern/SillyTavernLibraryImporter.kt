package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.bulkimport.QueuedSamplerOffer
import dev.marzahn.gloriana.logic.bulkimport.toBulkFailure
import dev.marzahn.gloriana.logic.characters.CharacterLookup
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
import dev.marzahn.gloriana.logic.lorebook.file.fileNames
import dev.marzahn.gloriana.logic.presets.file.PresetFileRead
import dev.marzahn.gloriana.logic.presets.presetName
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlin.uuid.Uuid

internal class SillyTavernLibraryImporter(
  private val reader: SillyTavernReader,
  private val library: KeyedLibrary,
  private val characterLookup: CharacterLookup,
  private val ids: IdFactory,
) {
  suspend fun importAll(state: SillyTavernRunState, settings: SillyTavernSettings) {
    importLorebooks(state, settings)
    importPresets(state)
    importGlobalRegexSet(state, settings)
  }

  private suspend fun importLorebooks(state: SillyTavernRunState, settings: SillyTavernSettings) {
    if (state.layout.worlds.isEmpty()) return
    val characterFileNames = characterLookup.fileNames()
    val existingKeys = library.lorebookKeys()
    state.forEachRead(
      entries = state.layout.worlds,
      kind = BulkItemKind.Lorebook,
      read = { entry -> reader.lorebook(entry, characterFileNames) },
    ) { path, read ->
      saveLorebook(state, path, read.withTagNames(settings.tagNamesById), existingKeys)
    }
  }

  private suspend fun saveLorebook(
    state: SillyTavernRunState,
    path: String,
    lorebook: Lorebook,
    existingKeys: MutableMap<LorebookDedupeKey, Uuid>,
  ) = state.saveKeyedItem(
    path = path,
    item = KeyedItem(lorebook.name, BulkItemKind.Lorebook, lorebookDedupeKey(lorebook), BulkImportedDetail.New),
    existingKeys = existingKeys,
  ) {
    library.saveLorebook(lorebook)
  }

  private suspend fun importPresets(state: SillyTavernRunState) {
    if (state.layout.presets.isEmpty()) return
    val existingKeys = library.presetKeys()
    state.forEachRead(state.layout.presets, BulkItemKind.Preset, { reader.preset(it) }) { path, read ->
      savePreset(state, path, read, existingKeys)
    }
  }

  private suspend fun savePreset(
    state: SillyTavernRunState,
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

  private suspend fun importGlobalRegexSet(state: SillyTavernRunState, settings: SillyTavernSettings) {
    if (settings.regexScripts.isEmpty()) return
    if (state.storageFull) {
      state.fail(path = null, BulkItemKind.RegexSet, BulkFileFailure.StorageFull)
    } else {
      saveGlobalRegexSet(state, RegexSet(ids.newId(), state.sourceName, settings.regexScripts))
    }
  }

  private suspend fun saveGlobalRegexSet(state: SillyTavernRunState, set: RegexSet) = state.saveKeyedItem(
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
}

private fun Lorebook.withTagNames(tagNamesById: Map<String, String>): Lorebook = copy(
  entries = entries.map { entry ->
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

private class KeyedItem<K>(
  val name: String,
  val kind: BulkItemKind,
  val dedupeKey: K,
  private val detail: BulkImportedDetail,
) {
  fun imported(id: Uuid) = BulkImportedItem(name, kind, id, detail)
}

private suspend fun <K> SillyTavernRunState.saveKeyedItem(
  path: String?,
  item: KeyedItem<K>,
  existingKeys: MutableMap<K, Uuid>,
  save: suspend () -> KeyedSaveOutcome,
) {
  if (item.dedupeKey in existingKeys) {
    tracker.recordSkipped(path, item.name, item.kind, BulkSkipReason.AlreadyInLibrary)
    return
  }
  when (val saved = save()) {
    is KeyedSaveOutcome.Saved -> {
      existingKeys[item.dedupeKey] = saved.id
      tracker.recordImported(path, item.imported(saved.id))
    }
    is KeyedSaveFailure -> fail(path, item.kind, saved.toBulkFailure())
  }
}
