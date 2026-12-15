package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.assets.AssetWriteLock
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.sillytavern.SillyTavernDirectoryImporter
import dev.marzahn.gloriana.logic.sillytavern.SillyTavernLayout
import dev.marzahn.gloriana.logic.sillytavern.detectSillyTavernLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CHANNEL_PER_WORKER = 4

class BulkImporter internal constructor(
  private val zipOpener: BulkZipOpener,
  private val classifier: BulkFileClassifier,
  private val stores: BulkWriterStores,
  private val sillyTavernImporter: SillyTavernDirectoryImporter,
  private val assetLock: AssetWriteLock,
  private val workerCount: Int = bulkImportWorkerCount(),
  private val batchSize: Int = BULK_BATCH_SIZE,
) {
  suspend fun import(
    source: BulkImportSource,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    onProgress: (BulkImportProgress) -> Unit = {},
    onSourceKind: (BulkSourceKind) -> Unit = {},
  ): BulkImportOutcome = assetLock.whileImporting {
    when (val opened = withContext(Dispatchers.IO) { openSource(source) }) {
      is OpenedSource.Failed -> ImportOutcome.Failed(opened.problem)
      is OpenedSource.SillyTavern -> {
        onSourceKind(BulkSourceKind.SillyTavernDataFolder)
        sillyTavernImporter.import(
          sourceName = source.displayName,
          layout = opened.layout,
          unreadableSubfolders = opened.unreadableSubfolders,
          alreadyInLibrary = alreadyInLibrary,
          onProgress = onProgress,
        )
      }
      is OpenedSource.Generic -> opened.sourceEntries.use { sourceEntries ->
        runPipeline(source, sourceEntries.entries, opened.unreadableSubfolders, alreadyInLibrary, onProgress)
      }
    }
  }

  private fun openSource(source: BulkImportSource): OpenedSource = when (source) {
    is BulkImportSource.Folder -> openFolder(source.folder)
    is BulkImportSource.SillyTavernDataFolder -> openSillyTavernFolder(source.folder)
    is BulkImportSource.Zip -> when (val opened = zipOpener.open(source.file)) {
      is BulkZipOpenResult.Failed -> OpenedSource.Failed(opened.problem)
      is BulkZipOpenResult.Opened -> OpenedSource.Generic(opened.entries, emptyList())
    }
  }

  private fun openFolder(folder: PickedFolder): OpenedSource =
    when (val listed = folder.listFiles()) {
      ListedFolder.Unavailable -> OpenedSource.Failed(BulkImportProblem.CantBeOpened)
      is ListedFolder.Listed -> if (listed.files.isEmpty() && listed.unreadableSubfolders.isEmpty()) {
        OpenedSource.Failed(BulkImportProblem.Empty)
      } else {
        val entries = listed.files.map { BulkSourceEntry(it.relativePath, it.file) }
        val layout = detectSillyTavernLayout(entries)
        if (layout != null) {
          OpenedSource.SillyTavern(layout, listed.unreadableSubfolders)
        } else {
          OpenedSource.Generic(FolderSourceEntries(entries), listed.unreadableSubfolders)
        }
      }
    }

  private fun openSillyTavernFolder(folder: PickedFolder): OpenedSource =
    when (val listed = folder.listFiles()) {
      ListedFolder.Unavailable -> OpenedSource.Failed(BulkImportProblem.CantBeOpened)
      is ListedFolder.Listed -> if (listed.files.isEmpty() && listed.unreadableSubfolders.isEmpty()) {
        OpenedSource.Failed(BulkImportProblem.Empty)
      } else {
        val entries = listed.files.map { BulkSourceEntry(it.relativePath, it.file) }
        val layout = detectSillyTavernLayout(entries)
        if (layout != null) {
          OpenedSource.SillyTavern(layout, listed.unreadableSubfolders)
        } else {
          OpenedSource.Failed(BulkImportProblem.NotASillyTavernDataFolder)
        }
      }
    }

  private suspend fun runPipeline(
    source: BulkImportSource,
    entries: List<BulkSourceEntry>,
    unreadableSubfolders: List<String>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    onProgress: (BulkImportProgress) -> Unit,
  ): BulkImportOutcome {
    val writer = BulkBatchWriter(
      stores = stores,
      sourceName = source.displayName,
      sourceKind = source.kind,
      allPaths = entries.map { it.relativePath } + unreadableSubfolders,
      alreadyInLibrary = alreadyInLibrary,
      onProgress = onProgress,
      batchSize = batchSize,
    )
    writer.emitInitialProgress()
    for (folderPath in unreadableSubfolders) {
      writer.recordPreFailed(folderPath, BulkFileFailure.CantBeOpened)
    }
    val report = try {
      streamAndWrite(entries, writer)
    } finally {
      writer.closePending()
    }
    return ImportOutcome.Completed(report)
  }

  private suspend fun streamAndWrite(entries: List<BulkSourceEntry>, writer: BulkBatchWriter): BulkImportReport {
    if (entries.isEmpty()) return writer.finish()
    val workers = workerCount.coerceAtLeast(1)
    return coroutineScope {
      val input = Channel<BulkSourceEntry>(Channel.BUFFERED)
      val output = Channel<BulkReadItem>(
        capacity = workers * CHANNEL_PER_WORKER,
        onUndeliveredElement = { it.close() },
      )
      val feeder = launch(Dispatchers.Default) {
        for (entry in entries) input.send(entry)
        input.close()
      }
      val readerJobs = List(workers) {
        launch(Dispatchers.Default) {
          for (entry in input) {
            val read = classifier.read(entry)
            try {
              output.send(read)
            } catch (cancelled: CancellationException) {
              read.close()
              throw cancelled
            }
          }
        }
      }
      launch(Dispatchers.Default) {
        try {
          readerJobs.forEach { it.join() }
        } finally {
          output.close()
        }
      }
      try {
        for (item in output) {
          writer.enqueue(item)
          if (writer.storageFull) {
            feeder.cancel()
            readerJobs.forEach { it.cancel() }
            break
          }
        }
      } finally {
        feeder.cancel()
        readerJobs.forEach { it.cancel() }
        drainAndClose(output)
      }
      writer.finish()
    }
  }

  private fun drainAndClose(channel: Channel<BulkReadItem>) {
    while (true) {
      val item = channel.tryReceive().getOrNull() ?: break
      item.close()
    }
  }
}

private sealed interface OpenedSource {
  data class Generic(
    val sourceEntries: BulkSourceEntries,
    val unreadableSubfolders: List<String>,
  ) : OpenedSource

  data class SillyTavern(
    val layout: SillyTavernLayout,
    val unreadableSubfolders: List<String>,
  ) : OpenedSource

  data class Failed(val problem: BulkImportProblem) : OpenedSource
}

private class FolderSourceEntries(override val entries: List<BulkSourceEntry>) : BulkSourceEntries {
  override fun close() = Unit
}
