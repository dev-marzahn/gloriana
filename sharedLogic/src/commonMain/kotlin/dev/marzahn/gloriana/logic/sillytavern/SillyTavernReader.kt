package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkSizeLimit
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceEntry
import dev.marzahn.gloriana.logic.characters.CardFileRead
import dev.marzahn.gloriana.logic.characters.CardReader
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.files.ByteSource
import dev.marzahn.gloriana.logic.files.JSON_FILE_LIMIT_BYTES
import dev.marzahn.gloriana.logic.files.LimitedRead
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.readWithin
import dev.marzahn.gloriana.logic.files.stripFileExtension
import dev.marzahn.gloriana.logic.files.utf8Text
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.file.CharacterFileNames
import dev.marzahn.gloriana.logic.lorebook.file.LorebookFileRead
import dev.marzahn.gloriana.logic.lorebook.file.LorebookJson
import dev.marzahn.gloriana.logic.lorebook.file.fileNames
import dev.marzahn.gloriana.logic.presets.file.PresetFileRead
import dev.marzahn.gloriana.logic.presets.file.PresetJsonReader
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

internal sealed interface SillyTavernFileRead<out T> {
  data class Read<T>(val value: T) : SillyTavernFileRead<T>

  data class Failed(val reason: BulkFileFailure) : SillyTavernFileRead<Nothing> {
    companion object {
      val DamagedJson = Failed(BulkFileFailure.Damaged(DamagedAs.Json))
    }
  }
}

internal class SillyTavernReader(
  private val cardReader: CardReader,
  private val presetReader: PresetJsonReader,
  private val characterLookup: CharacterLookup,
  private val ids: IdFactory,
  private val fileReads: CoroutineDispatcher = Dispatchers.IO,
) {
  suspend fun card(entry: BulkSourceEntry): CardFileRead = withContext(fileReads) { cardReader.read(entry.file) }

  suspend fun text(entry: BulkSourceEntry): SillyTavernFileRead<String> =
    withContext(fileReads) { readText(entry.file) }

  suspend fun settings(entry: BulkSourceEntry): SillyTavernFileRead<SillyTavernSettings> =
    parsed(entry) { text -> SillyTavernSettingsParser.parse(text, ids) }

  suspend fun characterFileNames(): CharacterFileNames = characterLookup.fileNames()

  suspend fun lorebook(entry: BulkSourceEntry, characters: CharacterFileNames): SillyTavernFileRead<Lorebook> =
    parsed(entry) { text ->
      val fallbackName = stripFileExtension(entry.relativePath.substringAfterLast('/'))
      when (val read = LorebookJson.read(text, fallbackName, ids, characters)) {
        LorebookFileRead.Damaged -> SillyTavernFileRead.Failed.DamagedJson
        LorebookFileRead.NotALorebook -> SillyTavernFileRead.Failed(BulkFileFailure.NotSupported)
        is LorebookFileRead.Read -> SillyTavernFileRead.Read(read.lorebook)
      }
    }

  suspend fun preset(entry: BulkSourceEntry): SillyTavernFileRead<PresetFileRead.Read> =
    parsed(entry) { text ->
      when (val read = presetReader.read(text)) {
        PresetFileRead.Damaged -> SillyTavernFileRead.Failed.DamagedJson
        PresetFileRead.NotAPreset -> SillyTavernFileRead.Failed(BulkFileFailure.NotSupported)
        is PresetFileRead.Read -> SillyTavernFileRead.Read(read)
      }
    }

  fun globalRegexSet(settings: SillyTavernSettings, name: String) = RegexSet(ids.newId(), name, settings.regexScripts)

  private suspend fun <T> parsed(
    entry: BulkSourceEntry,
    parse: (String) -> SillyTavernFileRead<T>,
  ): SillyTavernFileRead<T> = when (val read = text(entry)) {
    is SillyTavernFileRead.Read -> parse(read.value)
    is SillyTavernFileRead.Failed -> read
  }
}

private suspend fun readText(file: PickedFile): SillyTavernFileRead<String> = failingAs(
  SillyTavernFileRead.Failed(BulkFileFailure.CantBeOpened),
  storageFull = SillyTavernFileRead.Failed(BulkFileFailure.StorageFull),
) {
  when (val opened = file.open()) {
    OpenedFile.Unavailable -> SillyTavernFileRead.Failed(BulkFileFailure.CantBeOpened)
    is OpenedFile.Opened -> opened.source.use(::readOpened)
  }
}

private fun readOpened(source: ByteSource): SillyTavernFileRead<String> =
  when (val limited = readWithin(JSON_FILE_LIMIT_BYTES) { buf, off, len -> source.read(buf, off, len) }) {
    LimitedRead.TooLarge -> SillyTavernFileRead.Failed(BulkFileFailure.TooLarge(BulkSizeLimit.JsonFile))
    is LimitedRead.Read -> utf8Text(limited.bytes)
      ?.let { text -> SillyTavernFileRead.Read(text) }
      ?: SillyTavernFileRead.Failed.DamagedJson
  }
