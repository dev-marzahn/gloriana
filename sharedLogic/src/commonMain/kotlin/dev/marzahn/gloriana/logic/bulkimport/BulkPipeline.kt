package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.characters.CardMatches
import dev.marzahn.gloriana.logic.importing.KeyedLibrary
import dev.marzahn.gloriana.logic.storage.IdFactory

internal const val BULK_BATCH_SIZE = 50

internal class BulkPipeline(
  private val reader: BulkEntryReader,
  private val transactions: BatchTransactionRunner,
  private val cardMatches: CardMatches,
  private val library: KeyedLibrary,
  private val ids: IdFactory,
  private val batchSize: Int = BULK_BATCH_SIZE,
) {
  suspend fun run(run: BulkImportRun): BulkImportReport {
    val writer = BulkBatchWriter(transactions, cardMatches, library, ids, run, batchSize)
    writer.emitInitialProgress()
    for (folderPath in run.unreadableSubfolders) {
      writer.recordPreFailed(folderPath, BulkFileFailure.CantBeOpened)
    }
    return try {
      reader.readEach(run.entries) { item ->
        writer.enqueue(item)
        if (writer.storageFull) NextRead.Stop else NextRead.Continue
      }
      writer.finish()
    } finally {
      writer.closePending()
    }
  }
}
