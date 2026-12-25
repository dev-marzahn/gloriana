package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CardMatches
import dev.marzahn.gloriana.logic.characters.CardSaver
import dev.marzahn.gloriana.logic.characters.ImportDecision
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.importing.LibraryKeyIndex
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.presets.PresetImport
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.regexscripts.import.regexSetNameFromZip
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory

internal const val BULK_BATCH_SIZE = 50
private val CHARACTER_CANDIDATE_EXTENSIONS = setOf(".png", ".charx", ".json")

internal class BulkWriterStores(
  val database: GlorianaDatabase,
  val cardMatches: CardMatches,
  val cardSaver: CardSaver,
  val lorebooks: LorebookRepository,
  val presets: PresetRepository,
  val presetImport: PresetImport,
  val regexSets: RegexSetRepository,
  val ids: IdFactory,
  val faults: Faults,
)

internal class BulkBatchWriter(
  private val stores: BulkWriterStores,
  private val sourceName: String,
  private val sourceKind: BulkSourceKind,
  alreadyInLibrary: AlreadyInLibraryQuestion,
  allPaths: List<String>,
  onProgress: (BulkImportProgress) -> Unit,
  private val batchSize: Int = BULK_BATCH_SIZE,
) {
  private val keyIndex = LibraryKeyIndex(stores.lorebooks, stores.presets, stores.regexSets)
  private val tracker = BulkProgressTracker(allPaths, onProgress)
  private val transactionRunner = BatchTransactionRunner(stores, keyIndex, ::applyCommittedDelta)
  private val remainingCharacterCandidates = allPaths.filterTo(mutableSetOf()) { isCharacterCandidatePath(it) }
  private val pendingBatch = mutableListOf<PlannedWrite>()
  private val pendingCharacterKeys = mutableSetOf<Pair<String, String>>()
  private val looseRegexFiles = mutableListOf<Pair<String, List<RegexScript>>>()
  private val duplicateResolver = CharacterDuplicateResolver(alreadyInLibrary)
  var storageFull: Boolean = false
    private set

  fun emitInitialProgress() = tracker.emit(activeKind = null)

  fun recordPreFailed(path: String, reason: BulkFileFailure) {
    remainingCharacterCandidates.remove(path)
    tracker.recordFailure(path, kind = null, reason)
  }

  suspend fun enqueue(item: BulkReadItem) {
    remainingCharacterCandidates.remove(item.path)
    if (storageFull) {
      item.close()
      tracker.recordFailure(item.path, item.itemKind(), BulkFileFailure.StorageFull)
      return
    }
    when (item) {
      is BulkReadItem.Failed -> {
        if (item.reason == BulkFileFailure.StorageFull) {
          flushBatch()
          storageFull = true
        }
        tracker.recordFailure(item.path, item.kind, item.reason)
      }
      is BulkReadItem.Skipped -> tracker.recordSkipped(item.path, item.name, item.kind, item.reason)
      is BulkReadItem.LooseRegexScripts -> {
        tracker.registerKind(BulkItemKind.RegexSet)
        looseRegexFiles += item.path to item.scripts
      }
      is BulkReadItem.CharacterCard -> enqueueCharacter(item)
      is BulkReadItem.LorebookItem -> addToBatch(PlannedWrite.LorebookWrite(item.path, item.lorebook))
      is BulkReadItem.PresetItem -> addToBatch(PlannedWrite.PresetWrite(item.path, item.name, item.read))
      is BulkReadItem.RegexZipSet -> addToBatch(
        PlannedWrite.RegexSetWrite(
          paths = listOf(item.path),
          set = RegexSet(stores.ids.newId(), item.name, item.scripts),
          skippedEntries = item.skippedEntries,
        ),
      )
    }
  }

  suspend fun finish(): BulkImportReport {
    flushBatch()
    writeLooseRegexSet()
    if (storageFull) tracker.failRemainingAsStorageFull()
    tracker.emit(activeKind = null)
    return tracker.snapshotReport()
  }

  fun closePending() {
    for (item in pendingBatch) item.close()
    pendingBatch.clear()
    pendingCharacterKeys.clear()
  }

  private suspend fun enqueueCharacter(item: BulkReadItem.CharacterCard) {
    val fields = item.card.parsed.fields
    val key = matchKey(fields.name) to matchKey(fields.creator)
    if (key in pendingCharacterKeys) flushBatch()
    val fileName = item.path.substringAfterLast('/')
    val filesLeft = remainingCharacterCandidates.size
    val question = stores.cardMatches.matchFor(item.card, fileName, filesLeft)
    val decision = duplicateResolver.resolve(question, beforeAsk = ::flushBatch)
    if (decision == ImportDecision.LeaveOut) {
      item.close()
      val displayName = fields.name.ifBlank { fileName }
      tracker.recordSkipped(item.path, displayName, BulkItemKind.Character, BulkSkipReason.DuplicateLeftOut)
      return
    }
    pendingCharacterKeys += key
    addToBatch(PlannedWrite.CharacterWrite(item.path, item.card, decision))
  }

  private suspend fun addToBatch(write: PlannedWrite) {
    tracker.incrementKind(write.kind, doneDelta = 0, totalDelta = 1)
    pendingBatch += write
    if (pendingBatch.size >= batchSize) flushBatch()
  }

  private suspend fun writeLooseRegexSet() {
    if (looseRegexFiles.isEmpty()) return
    val sorted = looseRegexFiles.sortedBy { it.first }
    val paths = sorted.map { it.first }
    looseRegexFiles.clear()
    if (storageFull) {
      for (path in paths) tracker.recordFailure(path, BulkItemKind.RegexSet, BulkFileFailure.StorageFull)
      return
    }
    val setName = if (sourceKind == BulkSourceKind.Zip) regexSetNameFromZip(sourceName) else sourceName
    val set = RegexSet(stores.ids.newId(), setName, sorted.flatMap { it.second })
    addToBatch(PlannedWrite.RegexSetWrite(paths, set, looseFiles = true))
    flushBatch()
  }

  private suspend fun flushBatch() {
    if (pendingBatch.isEmpty()) return
    val batch = pendingBatch.toList()
    pendingBatch.clear()
    pendingCharacterKeys.clear()
    transactionRunner.run(batch)
  }

  private suspend fun applyCommittedDelta(staged: BatchDelta) {
    if (staged.newLorebookKeys.isNotEmpty()) keyIndex.lorebookKeys() += staged.newLorebookKeys
    if (staged.newPresetKeys.isNotEmpty()) keyIndex.presetKeys() += staged.newPresetKeys
    if (staged.newRegexKeys.isNotEmpty()) keyIndex.regexSetKeys() += staged.newRegexKeys
    if (staged.storageFull) storageFull = true
    tracker.applyDelta(staged)
  }
}

internal class CharacterDuplicateResolver(
  private val alreadyInLibrary: AlreadyInLibraryQuestion,
) {
  private var standingChoice: AlreadyInLibraryChoice? = null

  suspend fun resolve(
    question: AlreadyInLibrary?,
    beforeAsk: suspend () -> Unit = {},
  ): ImportDecision {
    if (question == null) return ImportDecision.New
    val choice = standingChoice ?: run {
      beforeAsk()
      alreadyInLibrary.ask(question).let { answer ->
        if (answer.forTheRestOfThePick) standingChoice = answer.choice
        answer.choice
      }
    }
    return when (choice) {
      AlreadyInLibraryChoice.Copy -> ImportDecision.Copy
      AlreadyInLibraryChoice.Update -> ImportDecision.UpdateMatch
      AlreadyInLibraryChoice.Cancel -> ImportDecision.LeaveOut
    }
  }
}

private fun isCharacterCandidatePath(path: String): Boolean {
  val name = path.substringAfterLast('/')
  val dot = name.lastIndexOf('.')
  if (dot < 0) return true
  return name.substring(dot).lowercase() in CHARACTER_CANDIDATE_EXTENSIONS
}

private fun BulkReadItem.itemKind(): BulkItemKind? = when (this) {
  is BulkReadItem.CharacterCard -> BulkItemKind.Character
  is BulkReadItem.LorebookItem -> BulkItemKind.Lorebook
  is BulkReadItem.PresetItem -> BulkItemKind.Preset
  is BulkReadItem.LooseRegexScripts, is BulkReadItem.RegexZipSet -> BulkItemKind.RegexSet
  is BulkReadItem.Skipped -> kind
  is BulkReadItem.Failed -> kind
}
