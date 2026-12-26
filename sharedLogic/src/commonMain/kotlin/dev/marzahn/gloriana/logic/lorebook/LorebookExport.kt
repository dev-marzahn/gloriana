package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.files.ExportDestination
import dev.marzahn.gloriana.logic.files.ExportWrite
import dev.marzahn.gloriana.logic.files.writeAll
import dev.marzahn.gloriana.logic.files.writeInBackground
import dev.marzahn.gloriana.logic.lorebook.file.CharacterFileNames
import dev.marzahn.gloriana.logic.lorebook.file.LorebookJson
import dev.marzahn.gloriana.logic.lorebook.file.fileNames
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookDao
import kotlin.uuid.Uuid

class LorebookExport internal constructor(private val dao: LorebookDao, private val characters: CharacterLookup) {
  suspend fun export(id: Uuid, destination: ExportDestination): LorebookExportResult =
    when (val stored = storedForExport(id)) {
      StoredForExport.Gone -> LorebookExportResult.Gone
      StoredForExport.Unreadable -> LorebookExportResult.Unreadable
      is StoredForExport.Found -> destination
        .writeInBackground { sink ->
          sink.writeAll(LorebookJson.write(stored.lorebook, stored.names).encodeToByteArray())
        }
        .asLorebookExport()
    }

  private suspend fun storedForExport(id: Uuid): StoredForExport = failingAs(StoredForExport.Unreadable) {
    dao.rows(id)?.let { StoredForExport.Found(it.toLorebook(), characters.fileNames()) } ?: StoredForExport.Gone
  }
}

private sealed interface StoredForExport {
  data class Found(val lorebook: Lorebook, val names: CharacterFileNames) : StoredForExport

  data object Gone : StoredForExport

  data object Unreadable : StoredForExport
}

private fun ExportWrite.asLorebookExport(): LorebookExportResult = when (this) {
  ExportWrite.Written -> LorebookExportResult.Exported
  is ExportWrite.Failed -> LorebookExportResult.Failed(problem)
}
