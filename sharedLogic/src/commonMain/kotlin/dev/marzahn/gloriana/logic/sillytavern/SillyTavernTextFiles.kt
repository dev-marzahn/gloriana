package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkSizeLimit
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.files.ByteSource
import dev.marzahn.gloriana.logic.files.JSON_FILE_LIMIT_BYTES
import dev.marzahn.gloriana.logic.files.LimitedRead
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.readWithin
import dev.marzahn.gloriana.logic.files.utf8Text

internal sealed interface SillyTavernTextRead {
  data class Read(val text: String) : SillyTavernTextRead

  data class Failed(val reason: BulkFileFailure) : SillyTavernTextRead
}

internal object SillyTavernTextFiles {
  suspend fun read(file: PickedFile): SillyTavernTextRead = failingAs(::mapFailure) {
    when (val opened = file.open()) {
      OpenedFile.Unavailable -> SillyTavernTextRead.Failed(BulkFileFailure.CantBeOpened)
      is OpenedFile.Opened -> opened.source.use(::readOpened)
    }
  }

  private fun readOpened(source: ByteSource): SillyTavernTextRead =
    when (val limited = readWithin(JSON_FILE_LIMIT_BYTES) { buf, off, len -> source.read(buf, off, len) }) {
      LimitedRead.TooLarge -> SillyTavernTextRead.Failed(BulkFileFailure.TooLarge(BulkSizeLimit.JsonFile))
      is LimitedRead.Read -> utf8Text(limited.bytes)
        ?.let(SillyTavernTextRead::Read)
        ?: SillyTavernTextRead.Failed(BulkFileFailure.Damaged(DamagedAs.Json))
    }

  private fun mapFailure(error: Exception): SillyTavernTextRead.Failed =
    SillyTavernTextRead.Failed(
      if (error.isStorageFull()) BulkFileFailure.StorageFull else BulkFileFailure.CantBeOpened,
    )
}
