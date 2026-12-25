package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.app.FallbackLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.ImportDecision
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.ImportedCard
import dev.marzahn.gloriana.logic.importing.KeyedPresetSaveOutcome
import dev.marzahn.gloriana.logic.importing.KeyedSaveOutcome
import dev.marzahn.gloriana.logic.importing.LibraryKeyIndex
import dev.marzahn.gloriana.logic.importing.lorebookDedupeKey
import dev.marzahn.gloriana.logic.importing.presetDedupeKey
import dev.marzahn.gloriana.logic.importing.regexSetDedupeKey
import dev.marzahn.gloriana.logic.importing.saveKeyedLorebook
import dev.marzahn.gloriana.logic.importing.saveKeyedPresetRead
import dev.marzahn.gloriana.logic.importing.saveKeyedRegexSet
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.presets.file.PresetFileRead
import dev.marzahn.gloriana.logic.regexscripts.import.SkippedRegexZipEntry
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class BatchTransactionRunner(
  private val stores: BulkWriterStores,
  private val keyIndex: LibraryKeyIndex,
  private val onCommitted: suspend (BatchDelta) -> Unit,
) {
  suspend fun run(batch: List<PlannedWrite>) {
    try {
      val ready = commitAssetsBeforeTransaction(batch)
      if (ready.isNotEmpty()) writeCommittedBatch(ready)
    } finally {
      for (item in batch) item.close()
    }
  }

  private suspend fun commitAssetsBeforeTransaction(batch: List<PlannedWrite>): List<PlannedWrite> {
    val ready = mutableListOf<PlannedWrite>()
    val preDelta = BatchDelta()
    for (item in batch) {
      if (preDelta.storageFull) {
        recordStorageFull(item, preDelta)
        continue
      }
      val assetFailure = if (item is PlannedWrite.CharacterWrite) {
        stores.characters.commitCardAssets(item.card)
      } else {
        null
      }
      if (assetFailure != null) {
        if (assetFailure == ImportFailure.StorageFull) preDelta.storageFull = true
        for (path in item.paths) preDelta.failed += BulkFailedFile(path, item.kind, assetFailure.toBulkFailure())
        preDelta.donePaths += item.paths
        preDelta.kindDone += item.kind
      } else {
        ready += item
      }
    }
    if (preDelta.donePaths.isNotEmpty()) onCommitted(preDelta)
    return ready
  }

  private suspend fun writeCommittedBatch(batch: List<PlannedWrite>) {
    val staged = BatchDelta()
    val hitStorageFull = runStorageCheckedTransaction {
      for (item in batch) {
        executeItem(item, staged)
        if (staged.storageFull) throw BatchStorageFullException()
      }
    }
    if (hitStorageFull) {
      replayIndividuallyUntilStorageFull(batch)
    } else {
      onCommitted(staged)
    }
  }

  private suspend fun replayIndividuallyUntilStorageFull(batch: List<PlannedWrite>) {
    val combined = BatchDelta()
    for (item in batch) {
      if (combined.storageFull) {
        recordStorageFull(item, combined)
        continue
      }
      val single = BatchDelta()
      val failedWithStorageFull = runStorageCheckedTransaction {
        executeItem(item, single)
        if (single.storageFull) throw BatchStorageFullException()
      }
      if (failedWithStorageFull) {
        combined.storageFull = true
        recordStorageFull(item, combined)
      } else {
        onCommitted(single)
      }
    }
    if (combined.donePaths.isNotEmpty() || combined.storageFull) onCommitted(combined)
  }

  private suspend fun runStorageCheckedTransaction(block: suspend () -> Unit): Boolean = try {
    failingAs({ error ->
      if (!error.isStorageFull()) throw error
      FallbackLog.record(error)
      true
    }) {
      stores.database.writeTransaction { block() }
      false
    }
  } catch (_: BatchStorageFullException) {
    true
  }

  private suspend fun executeItem(item: PlannedWrite, staged: BatchDelta) {
    val saved = item.execute(stores, keyIndex, staged)
    if (saved) stores.faults.reached(BulkImportWritePoint.AfterItemSavedInBatch)
    staged.donePaths += item.paths
    staged.kindDone += item.kind
  }

  private fun recordStorageFull(item: PlannedWrite, staged: BatchDelta) {
    item.recordSkippedEntries(staged)
    for (path in item.paths) staged.failed += BulkFailedFile(path, item.kind, BulkFileFailure.StorageFull)
    staged.donePaths += item.paths
    staged.kindDone += item.kind
  }
}

private class BatchStorageFullException : Exception()

internal sealed interface PlannedWrite : AutoCloseable {
  val paths: List<String>
  val kind: BulkItemKind

  override fun close() = Unit

  fun recordSkippedEntries(staged: BatchDelta) = Unit

  suspend fun execute(stores: BulkWriterStores, keyIndex: LibraryKeyIndex, staged: BatchDelta): Boolean

  class CharacterWrite(
    val path: String,
    val card: ImportedCard,
    val decision: ImportDecision,
  ) : PlannedWrite {
    override val paths: List<String> = listOf(path)
    override val kind: BulkItemKind = BulkItemKind.Character

    override fun close() = card.close()

    override suspend fun execute(stores: BulkWriterStores, keyIndex: LibraryKeyIndex, staged: BatchDelta): Boolean {
      val name = card.parsed.fields.name.ifBlank { path.substringAfterLast('/') }
      return when (val result = stores.characters.writeCommittedCard(card, decision)) {
        is FileImportResult.Imported -> {
          staged.recordCharacter(name, result.id, result.bulkDetail())
          true
        }
        is FileImportResult.Updated -> {
          staged.recordCharacter(name, result.id, BulkImportedDetail.Updated)
          true
        }
        FileImportResult.LeftOut -> {
          staged.skipped += BulkSkippedItem(name, BulkItemKind.Character, BulkSkipReason.DuplicateLeftOut)
          false
        }
        is FileImportResult.Failed -> {
          if (result.reason == ImportFailure.StorageFull) staged.storageFull = true
          staged.failed += BulkFailedFile(path, BulkItemKind.Character, result.reason.toBulkFailure())
          false
        }
      }
    }
  }

  class LorebookWrite(val path: String, val lorebook: Lorebook) : PlannedWrite {
    override val paths: List<String> = listOf(path)
    override val kind: BulkItemKind = BulkItemKind.Lorebook

    override suspend fun execute(stores: BulkWriterStores, keyIndex: LibraryKeyIndex, staged: BatchDelta): Boolean {
      val existing = keyIndex.lorebookKeys()
      val key = lorebookDedupeKey(lorebook)
      if (key in existing || key in staged.newLorebookKeys) {
        staged.skipped += BulkSkippedItem(lorebook.name, BulkItemKind.Lorebook, BulkSkipReason.AlreadyInLibrary)
        return false
      }
      return when (val saved = saveKeyedLorebook(stores.lorebooks, lorebook)) {
        is KeyedSaveOutcome.Saved -> {
          staged.newLorebookKeys[key] = saved.id
          staged.imported += BulkImportedItem(lorebook.name, BulkItemKind.Lorebook, saved.id, BulkImportedDetail.New)
          true
        }
        KeyedSaveOutcome.StorageFull -> {
          staged.storageFull = true
          staged.failed += BulkFailedFile(path, BulkItemKind.Lorebook, BulkFileFailure.StorageFull)
          false
        }
        KeyedSaveOutcome.CouldNotSave -> {
          staged.failed += BulkFailedFile(path, BulkItemKind.Lorebook, BulkFileFailure.CouldNotSave)
          false
        }
      }
    }
  }

  class PresetWrite(val path: String, val name: String, val read: PresetFileRead.Read) : PlannedWrite {
    override val paths: List<String> = listOf(path)
    override val kind: BulkItemKind = BulkItemKind.Preset

    override suspend fun execute(stores: BulkWriterStores, keyIndex: LibraryKeyIndex, staged: BatchDelta): Boolean {
      val existing = keyIndex.presetKeys()
      val key = presetDedupeKey(name, read.content)
      if (key in existing || key in staged.newPresetKeys) {
        staged.skipped += BulkSkippedItem(name, BulkItemKind.Preset, BulkSkipReason.AlreadyInLibrary)
        return false
      }
      return when (val saved = saveKeyedPresetRead(stores.presetImport, name, read)) {
        is KeyedPresetSaveOutcome.Saved -> {
          staged.newPresetKeys[key] = saved.id
          val hasSamplers = !saved.samplers.isEmpty
          staged.imported += BulkImportedItem(
            name = name,
            kind = BulkItemKind.Preset,
            id = saved.id,
            detail = BulkImportedDetail.Preset(saved.credentialsSkipped, hasSamplers),
          )
          if (hasSamplers) staged.samplerOffers += QueuedSamplerOffer(saved.id, name, saved.samplers)
          true
        }
        KeyedPresetSaveOutcome.StorageFull -> {
          staged.storageFull = true
          staged.failed += BulkFailedFile(path, BulkItemKind.Preset, BulkFileFailure.StorageFull)
          false
        }
        KeyedPresetSaveOutcome.CouldNotSave -> {
          staged.failed += BulkFailedFile(path, BulkItemKind.Preset, BulkFileFailure.CouldNotSave)
          false
        }
      }
    }
  }

  class RegexSetWrite(
    override val paths: List<String>,
    val set: RegexSet,
    val skippedEntries: List<SkippedRegexZipEntry> = emptyList(),
    val looseFiles: Boolean = false,
  ) : PlannedWrite {
    override val kind: BulkItemKind = BulkItemKind.RegexSet

    override fun recordSkippedEntries(staged: BatchDelta) {
      val zipPrefix = paths.singleOrNull() ?: return
      for (skippedEntry in skippedEntries) {
        staged.failed += BulkFailedFile(
          name = "$zipPrefix/${skippedEntry.name}",
          kind = BulkItemKind.RegexSet,
          reason = skippedEntry.reason.toBulkFailure(),
        )
      }
    }

    override suspend fun execute(stores: BulkWriterStores, keyIndex: LibraryKeyIndex, staged: BatchDelta): Boolean {
      recordSkippedEntries(staged)
      val existing = keyIndex.regexSetKeys()
      val key = regexSetDedupeKey(set)
      if (key in existing || key in staged.newRegexKeys) {
        val skippedName = if (looseFiles && paths.isNotEmpty()) {
          "${set.name} (${paths.joinToString(", ")})"
        } else {
          set.name
        }
        staged.skipped += BulkSkippedItem(skippedName, BulkItemKind.RegexSet, BulkSkipReason.AlreadyInLibrary)
        return false
      }
      return when (val saved = saveKeyedRegexSet(stores.regexSets, set)) {
        is KeyedSaveOutcome.Saved -> {
          staged.newRegexKeys[key] = saved.id
          staged.imported += BulkImportedItem(
            name = set.name,
            kind = BulkItemKind.RegexSet,
            id = saved.id,
            detail = BulkImportedDetail.RegexSet(set.scripts.size),
          )
          true
        }
        KeyedSaveOutcome.StorageFull -> {
          staged.storageFull = true
          for (path in paths) staged.failed += BulkFailedFile(path, BulkItemKind.RegexSet, BulkFileFailure.StorageFull)
          false
        }
        KeyedSaveOutcome.CouldNotSave -> {
          for (path in paths) staged.failed += BulkFailedFile(path, BulkItemKind.RegexSet, BulkFileFailure.CouldNotSave)
          false
        }
      }
    }
  }
}

private fun BatchDelta.recordCharacter(name: String, id: Uuid, detail: BulkImportedDetail) {
  imported += BulkImportedItem(name, BulkItemKind.Character, id, detail)
}

internal fun FileImportResult.Imported.bulkDetail(): BulkImportedDetail =
  if (copied) BulkImportedDetail.Copied else BulkImportedDetail.New

internal fun ImportFailure.toBulkFailure(): BulkFileFailure = when (this) {
  ImportFailure.CantBeOpened -> BulkFileFailure.CantBeOpened
  is ImportFailure.Damaged -> BulkFileFailure.Damaged(readAs)
  ImportFailure.NotACharacterCard -> BulkFileFailure.NotSupported
  is ImportFailure.TooLarge -> BulkFileFailure.TooLarge(limit.toBulkSizeLimit())
  ImportFailure.Unsafe -> BulkFileFailure.Unsafe
  ImportFailure.StorageFull -> BulkFileFailure.StorageFull
  ImportFailure.CouldNotSave -> BulkFileFailure.CouldNotSave
}
