package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.importing.KeyedLibrary
import dev.marzahn.gloriana.logic.importing.LibraryKeyIndex

internal class CommittedBatches(library: KeyedLibrary, private val tracker: BulkProgressTracker) {
  val keyIndex = LibraryKeyIndex(library)
  var storageFull: Boolean = false
    private set

  fun stopForFullStorage() {
    storageFull = true
  }

  suspend fun add(delta: BatchDelta) {
    if (delta.newLorebookKeys.isNotEmpty()) keyIndex.lorebookKeys() += delta.newLorebookKeys
    if (delta.newPresetKeys.isNotEmpty()) keyIndex.presetKeys() += delta.newPresetKeys
    if (delta.newRegexKeys.isNotEmpty()) keyIndex.regexSetKeys() += delta.newRegexKeys
    if (delta.storageFull) stopForFullStorage()
    tracker.applyDelta(delta)
  }
}
