package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.files.PickedFile
import org.koin.core.module.Module

internal data class BulkSourceEntry(
  val relativePath: String,
  val file: PickedFile,
  val oversizedEntry: Boolean = false,
)

internal interface BulkSourceEntries : AutoCloseable {
  val entries: List<BulkSourceEntry>
}

internal sealed interface BulkZipOpenResult {
  data class Opened(val entries: BulkSourceEntries) : BulkZipOpenResult

  data class Failed(val problem: BulkImportProblem) : BulkZipOpenResult
}

internal interface BulkZipOpener {
  fun open(file: PickedFile): BulkZipOpenResult
}

internal class BulkZipEntryDamagedException(cause: Throwable) : RuntimeException(cause)

internal class BulkZipEntryUnsafeException(cause: Throwable) : RuntimeException(cause)

internal expect val bulkImportPlatformModule: Module

internal expect fun bulkImportWorkerCount(): Int
