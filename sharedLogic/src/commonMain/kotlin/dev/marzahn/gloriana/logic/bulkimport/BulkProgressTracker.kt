package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.importing.LorebookDedupeKey
import dev.marzahn.gloriana.logic.importing.PresetDedupeKey
import dev.marzahn.gloriana.logic.importing.RegexSetDedupeKey
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import kotlin.uuid.Uuid

internal class BulkProgressTracker(
  allPaths: List<String>,
  private val onProgress: (BulkImportProgress) -> Unit,
) {
  private val totalFiles = allPaths.size
  private val remainingPaths = linkedSetOf<String>().apply { addAll(allPaths) }
  private val imported = mutableListOf<BulkImportedItem>()
  private val skipped = mutableListOf<BulkSkippedItem>()
  private val failed = mutableListOf<BulkFailedFile>()
  private val samplerOffers = mutableListOf<QueuedSamplerOffer>()
  private val kindCounters = linkedMapOf<BulkItemKind, KindCounter>()
  private var filesDone = 0

  fun registerKind(kind: BulkItemKind) {
    kindCounters.getOrPut(kind) { KindCounter() }
  }

  fun incrementKind(kind: BulkItemKind, doneDelta: Int, totalDelta: Int) {
    val counter = kindCounters.getOrPut(kind) { KindCounter() }
    counter.done += doneDelta
    counter.total += totalDelta
  }

  fun recordImported(
    path: String?,
    item: BulkImportedItem,
    samplerOffer: QueuedSamplerOffer? = null,
  ) {
    incrementKind(item.kind, doneDelta = 1, totalDelta = 1)
    imported += item
    if (samplerOffer != null) samplerOffers += samplerOffer
    if (path != null) markDone(path, item.kind) else emit(item.kind)
  }

  fun recordSkipped(path: String?, name: String, kind: BulkItemKind, reason: BulkSkipReason) {
    incrementKind(kind, doneDelta = 1, totalDelta = 1)
    skipped += BulkSkippedItem(name, kind, reason)
    if (path != null) markDone(path, kind) else emit(kind)
  }

  fun recordFailure(path: String?, kind: BulkItemKind?, reason: BulkFileFailure) {
    if (kind != null) incrementKind(kind, doneDelta = 1, totalDelta = 1)
    failed += BulkFailedFile(path.orEmpty(), kind, reason)
    if (path != null) markDone(path, kind) else emit(kind)
  }

  fun applyDelta(staged: BatchDelta) {
    imported += staged.imported
    skipped += staged.skipped
    failed += staged.failed
    samplerOffers += staged.samplerOffers
    for (kind in staged.kindDone) incrementKind(kind, doneDelta = 1, totalDelta = 0)
    for (path in staged.donePaths) if (remainingPaths.remove(path)) filesDone++
    emit(activeKind = staged.kindDone.lastOrNull())
  }

  fun failRemainingAsStorageFull() {
    for (path in remainingPaths.toList()) {
      failed += BulkFailedFile(path, kind = null, BulkFileFailure.StorageFull)
      remainingPaths.remove(path)
      filesDone++
    }
  }

  fun emit(activeKind: BulkItemKind?) {
    val kindsSnapshot = kindProgressSnapshot(activeKind)
    val importedSnapshot = imported.toList()
    val skippedSnapshot = skipped.toList()
    val failedSnapshot = failed.toList()
    val offersSnapshot = samplerOffers.toList()
    val remainingSnapshot = remainingPaths.toList()
    onProgress(
      BulkImportProgress(
        progress = TaskProgress(done = filesDone, of = totalFiles),
        reading = false,
        kinds = kindsSnapshot,
        buildCutReport = {
          val cutFailures = remainingSnapshot.map { path ->
            BulkFailedFile(path, kind = null, BulkFileFailure.BackgroundTimeRanOut)
          }
          BulkImportReport(importedSnapshot, skippedSnapshot, failedSnapshot + cutFailures, offersSnapshot)
        },
        buildFailureReport = {
          val remainingFailures = remainingSnapshot.map { path ->
            BulkFailedFile(path, kind = null, BulkFileFailure.CouldNotSave)
          }
          BulkImportReport(importedSnapshot, skippedSnapshot, failedSnapshot + remainingFailures, offersSnapshot)
        },
      ),
    )
  }

  fun snapshotReport(): BulkImportReport =
    BulkImportReport(imported.toList(), skipped.toList(), failed.toList(), samplerOffers.toList())

  private fun markDone(path: String, activeKind: BulkItemKind?) {
    if (remainingPaths.remove(path)) filesDone++
    emit(activeKind)
  }

  private fun kindProgressSnapshot(activeKind: BulkItemKind?): List<BulkKindProgress> =
    BulkItemKind.entries.mapNotNull { kind ->
      val counter = kindCounters[kind] ?: return@mapNotNull null
      BulkKindProgress(kind, counter.done, counter.total, active = kind == activeKind && counter.done < counter.total)
    }
}

private class KindCounter(var done: Int = 0, var total: Int = 0)

internal class BatchDelta {
  val imported = mutableListOf<BulkImportedItem>()
  val skipped = mutableListOf<BulkSkippedItem>()
  val failed = mutableListOf<BulkFailedFile>()
  val samplerOffers = mutableListOf<QueuedSamplerOffer>()
  val donePaths = mutableListOf<String>()
  val kindDone = mutableListOf<BulkItemKind>()
  val newLorebookKeys = mutableMapOf<LorebookDedupeKey, Uuid>()
  val newPresetKeys = mutableMapOf<PresetDedupeKey, Uuid>()
  val newRegexKeys = mutableMapOf<RegexSetDedupeKey, Uuid>()
  var storageFull: Boolean = false
}
