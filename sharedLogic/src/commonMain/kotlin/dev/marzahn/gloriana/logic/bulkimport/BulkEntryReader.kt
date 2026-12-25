package dev.marzahn.gloriana.logic.bulkimport

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val CHANNEL_PER_WORKER = 4

internal enum class NextRead { Continue, Stop }

internal class BulkEntryReader(
  private val classifier: BulkFileClassifier,
  private val workerCount: Int = bulkImportWorkerCount(),
  private val entryReading: CoroutineDispatcher = Dispatchers.Default,
) {
  suspend fun readEach(entries: List<BulkSourceEntry>, onRead: suspend (BulkReadItem) -> NextRead) {
    if (entries.isEmpty()) return
    val workers = workerCount.coerceAtLeast(1)
    coroutineScope {
      val input = Channel<BulkSourceEntry>(Channel.BUFFERED)
      val output = Channel<BulkReadItem>(
        capacity = workers * CHANNEL_PER_WORKER,
        onUndeliveredElement = { it.close() },
      )
      val feeder = launch(entryReading) {
        for (entry in entries) input.send(entry)
        input.close()
      }
      val readerJobs = List(workers) {
        launch(entryReading) {
          for (entry in input) output.send(classifier.read(entry))
        }
      }
      launch(entryReading) {
        try {
          readerJobs.forEach { it.join() }
        } finally {
          output.close()
        }
      }
      try {
        for (item in output) {
          if (onRead(item) == NextRead.Stop) break
        }
      } finally {
        feeder.cancel()
        readerJobs.forEach { it.cancel() }
        output.cancel()
      }
    }
  }
}
