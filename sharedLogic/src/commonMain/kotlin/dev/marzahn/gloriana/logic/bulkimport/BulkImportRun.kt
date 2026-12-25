package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.regexscripts.import.regexSetNameFromZip

internal class BulkImportRun(
  private val source: BulkImportSource,
  val entries: List<BulkSourceEntry>,
  val unreadableSubfolders: List<String>,
  val alreadyInLibrary: AlreadyInLibraryQuestion,
  val onProgress: (BulkImportProgress) -> Unit,
) {
  val paths: List<String> = entries.map { it.relativePath } + unreadableSubfolders

  val looseRegexSetName: String
    get() = when (source) {
      is BulkImportSource.Zip -> regexSetNameFromZip(source.displayName)
      is BulkImportSource.Folder, is BulkImportSource.SillyTavernDataFolder -> source.displayName
    }
}
