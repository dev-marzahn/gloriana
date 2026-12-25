package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.assets.AssetWriteLock
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.sillytavern.SillyTavernDirectoryImporter

class BulkImporter internal constructor(
  private val sources: BulkSourceOpener,
  private val pipeline: BulkPipeline,
  private val sillyTavernImporter: SillyTavernDirectoryImporter,
  private val assetLock: AssetWriteLock,
) {
  suspend fun import(
    source: BulkImportSource,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    onProgress: (BulkImportProgress) -> Unit = {},
    onSourceKind: (BulkSourceKind) -> Unit = {},
  ): BulkImportOutcome = assetLock.whileImporting {
    when (val opened = sources.open(source)) {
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
        val run = BulkImportRun(
          source = source,
          entries = sourceEntries.entries,
          unreadableSubfolders = opened.unreadableSubfolders,
          alreadyInLibrary = alreadyInLibrary,
          onProgress = onProgress,
        )
        ImportOutcome.Completed(pipeline.run(run))
      }
    }
  }
}
