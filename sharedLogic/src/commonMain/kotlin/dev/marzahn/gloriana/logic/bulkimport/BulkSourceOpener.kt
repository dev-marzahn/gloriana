package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.sillytavern.SillyTavernLayout
import dev.marzahn.gloriana.logic.sillytavern.detectSillyTavernLayout
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

internal sealed interface OpenedSource {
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

internal class BulkSourceOpener(
  private val zipOpener: BulkZipOpener,
  private val sourceOpening: CoroutineDispatcher = Dispatchers.IO,
) {
  suspend fun open(source: BulkImportSource): OpenedSource = withContext(sourceOpening) {
    when (source) {
      is BulkImportSource.Folder -> openFolder(source.folder) { entries, unreadableSubfolders ->
        OpenedSource.Generic(FolderSourceEntries(entries), unreadableSubfolders)
      }
      is BulkImportSource.SillyTavernDataFolder -> openFolder(source.folder) { _, _ ->
        OpenedSource.Failed(BulkImportProblem.NotASillyTavernDataFolder)
      }
      is BulkImportSource.Zip -> when (val opened = zipOpener.open(source.file)) {
        is BulkZipOpenResult.Failed -> OpenedSource.Failed(opened.problem)
        is BulkZipOpenResult.Opened -> OpenedSource.Generic(opened.entries, emptyList())
      }
    }
  }

  private fun openFolder(
    folder: PickedFolder,
    whenNotSillyTavern: (List<BulkSourceEntry>, List<String>) -> OpenedSource,
  ): OpenedSource = when (val listed = folder.listFiles()) {
    ListedFolder.Unavailable -> OpenedSource.Failed(BulkImportProblem.CantBeOpened)
    is ListedFolder.Listed -> if (listed.files.isEmpty() && listed.unreadableSubfolders.isEmpty()) {
      OpenedSource.Failed(BulkImportProblem.Empty)
    } else {
      val entries = listed.files.map { BulkSourceEntry(it.relativePath, it.file) }
      val layout = detectSillyTavernLayout(entries)
      if (layout != null) {
        OpenedSource.SillyTavern(layout, listed.unreadableSubfolders)
      } else {
        whenNotSillyTavern(entries, listed.unreadableSubfolders)
      }
    }
  }
}

private class FolderSourceEntries(override val entries: List<BulkSourceEntry>) : BulkSourceEntries {
  override fun close() = Unit
}
