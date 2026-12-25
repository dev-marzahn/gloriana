package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.app.FallbackLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.CardSaver
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.ImportDecision
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.ImportedCard
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.importing.KeyedLibrary
import dev.marzahn.gloriana.logic.importing.KeyedPresetSaveOutcome
import dev.marzahn.gloriana.logic.importing.KeyedSaveFailure
import dev.marzahn.gloriana.logic.importing.KeyedSaveOutcome
import dev.marzahn.gloriana.logic.importing.LibraryKeyIndex
import dev.marzahn.gloriana.logic.importing.lorebookDedupeKey
import dev.marzahn.gloriana.logic.importing.presetDedupeKey
import dev.marzahn.gloriana.logic.importing.regexSetDedupeKey
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.presets.file.PresetFileRead
import dev.marzahn.gloriana.logic.regexscripts.import.SkippedRegexZipEntry
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class BatchTransactionRunner(
  private val database: GlorianaDatabase,
  private val cardSaver: CardSaver,
  private val library: KeyedLibrary,
  private val faults: Faults,
) {
  suspend fun write(batch: List<PlannedWrite>, committed: CommittedBatches) {
    try {
      val ready = commitAssetsBeforeTransaction(batch, committed)
      if (ready.isNotEmpty()) writeCommittedBatch(ready, committed)
    } finally {
      for (item in batch) item.close()
    }
  }

  private suspend fun commitAssetsBeforeTransaction(
    batch: List<PlannedWrite>,
    committed: CommittedBatches,
  ): List<PlannedWrite> {
    val ready = mutableListOf<PlannedWrite>()
    val preDelta = BatchDelta()
    for (item in batch) {
      if (preDelta.storageFull) {
        recordStorageFull(item, preDelta)
        continue
      }
      val assetFailure = if (item is PlannedWrite.CharacterWrite) {
        cardSaver.commitAssets(item.card)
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
    if (preDelta.donePaths.isNotEmpty()) committed.add(preDelta)
    return ready
  }

  private suspend fun writeCommittedBatch(batch: List<PlannedWrite>, committed: CommittedBatches) {
    val staged = BatchDelta()
    val hitStorageFull = runStorageCheckedTransaction {
      for (item in batch) {
        executeItem(item, committed.keyIndex, staged)
        if (staged.storageFull) throw BatchStorageFullException()
      }
    }
    if (hitStorageFull) {
      replayIndividuallyUntilStorageFull(batch, committed)
    } else {
      committed.add(staged)
    }
  }

  private suspend fun replayIndividuallyUntilStorageFull(batch: List<PlannedWrite>, committed: CommittedBatches) {
    val combined = BatchDelta()
    for (item in batch) {
      if (combined.storageFull) {
        recordStorageFull(item, combined)
        continue
      }
      val single = BatchDelta()
      val failedWithStorageFull = runStorageCheckedTransaction {
        executeItem(item, committed.keyIndex, single)
        if (single.storageFull) throw BatchStorageFullException()
      }
      if (failedWithStorageFull) {
        combined.storageFull = true
        recordStorageFull(item, combined)
      } else {
        committed.add(single)
      }
    }
    if (combined.donePaths.isNotEmpty() || combined.storageFull) committed.add(combined)
  }

  private suspend fun runStorageCheckedTransaction(block: suspend () -> Unit): Boolean = try {
    failingAs({ error ->
      if (!error.isStorageFull()) throw error
      FallbackLog.record(error)
      true
    }) {
      database.writeTransaction { block() }
      false
    }
  } catch (_: BatchStorageFullException) {
    true
  }

  private suspend fun executeItem(item: PlannedWrite, keyIndex: LibraryKeyIndex, staged: BatchDelta) {
    val saved = when (item) {
      is PlannedWrite.CharacterWrite -> item.execute(cardSaver, staged)
      is PlannedWrite.KeyedWrite -> item.execute(library, keyIndex, staged)
    }
    if (saved) faults.reached(BulkImportWritePoint.AfterItemSavedInBatch)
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

  sealed interface KeyedWrite : PlannedWrite {
    suspend fun execute(library: KeyedLibrary, keyIndex: LibraryKeyIndex, staged: BatchDelta): Boolean
  }

  class CharacterWrite(
    val path: String,
    val card: ImportedCard,
    val decision: ImportDecision,
  ) : PlannedWrite {
    override val paths: List<String> = listOf(path)
    override val kind: BulkItemKind = BulkItemKind.Character

    override fun close() = card.close()

    suspend fun execute(cardSaver: CardSaver, staged: BatchDelta): Boolean {
      val name = card.parsed.fields.name.ifBlank { path.substringAfterLast('/') }
      return when (val result = cardSaver.saveCommitted(card, decision)) {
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

  class LorebookWrite(val path: String, val lorebook: Lorebook) : KeyedWrite {
    override val paths: List<String> = listOf(path)
    override val kind: BulkItemKind = BulkItemKind.Lorebook

    override suspend fun execute(library: KeyedLibrary, keyIndex: LibraryKeyIndex, staged: BatchDelta): Boolean {
      val existing = keyIndex.lorebookKeys()
      val key = lorebookDedupeKey(lorebook)
      if (key in existing || key in staged.newLorebookKeys) {
        staged.skipped += BulkSkippedItem(lorebook.name, BulkItemKind.Lorebook, BulkSkipReason.AlreadyInLibrary)
        return false
      }
      return when (val saved = library.saveLorebook(lorebook)) {
        is KeyedSaveOutcome.Saved -> {
          staged.newLorebookKeys[key] = saved.id
          staged.imported += BulkImportedItem(lorebook.name, BulkItemKind.Lorebook, saved.id, BulkImportedDetail.New)
          true
        }
        is KeyedSaveFailure -> {
          staged.recordSaveFailure(this, saved)
          false
        }
      }
    }
  }

  class PresetWrite(val path: String, val name: String, val read: PresetFileRead.Read) : KeyedWrite {
    override val paths: List<String> = listOf(path)
    override val kind: BulkItemKind = BulkItemKind.Preset

    override suspend fun execute(library: KeyedLibrary, keyIndex: LibraryKeyIndex, staged: BatchDelta): Boolean {
      val existing = keyIndex.presetKeys()
      val key = presetDedupeKey(name, read.content)
      if (key in existing || key in staged.newPresetKeys) {
        staged.skipped += BulkSkippedItem(name, BulkItemKind.Preset, BulkSkipReason.AlreadyInLibrary)
        return false
      }
      return when (val saved = library.savePresetFile(name, read)) {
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
        is KeyedSaveFailure -> {
          staged.recordSaveFailure(this, saved)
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
  ) : KeyedWrite {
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

    override suspend fun execute(library: KeyedLibrary, keyIndex: LibraryKeyIndex, staged: BatchDelta): Boolean {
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
      return when (val saved = library.saveRegexSet(set)) {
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
        is KeyedSaveFailure -> {
          staged.recordSaveFailure(this, saved)
          false
        }
      }
    }
  }
}

private fun BatchDelta.recordCharacter(name: String, id: Uuid, detail: BulkImportedDetail) {
  imported += BulkImportedItem(name, BulkItemKind.Character, id, detail)
}

private fun BatchDelta.recordSaveFailure(write: PlannedWrite, failure: KeyedSaveFailure) {
  if (failure == KeyedSaveFailure.StorageFull) storageFull = true
  for (path in write.paths) failed += BulkFailedFile(path, write.kind, failure.toBulkFailure())
}

internal fun KeyedSaveFailure.toBulkFailure(): BulkFileFailure = when (this) {
  KeyedSaveFailure.StorageFull -> BulkFileFailure.StorageFull
  KeyedSaveFailure.CouldNotSave -> BulkFileFailure.CouldNotSave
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
