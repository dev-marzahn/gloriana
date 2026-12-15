package dev.marzahn.gloriana.logic.regexscripts.import

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJson
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import org.koin.core.module.Module
import kotlin.uuid.Uuid

private const val ZIP_EXTENSION = ".zip"
private const val DEFAULT_SET_NAME = "Regex set"

enum class RegexZipSkipReason {
  NotARegexScript,
  TooLarge,
  Unsafe,
  Damaged,
}

data class SkippedRegexZipEntry(
  val name: String,
  val reason: RegexZipSkipReason,
)

enum class RegexSetZipImportFailure {
  CantBeOpened,
  Damaged,
  Unsafe,
  StorageFull,
  CouldNotSave,
}

sealed interface RegexSetZipImportResult {
  data class Imported(
    val set: RegexSet,
    val skippedFiles: List<SkippedRegexZipEntry>,
  ) : RegexSetZipImportResult

  data class NoValidScripts(
    val skippedFiles: List<SkippedRegexZipEntry>,
  ) : RegexSetZipImportResult

  data class Failed(val reason: RegexSetZipImportFailure) : RegexSetZipImportResult
}

internal sealed interface RegexZipEntry {
  data class Text(val name: String, val text: String) : RegexZipEntry

  data class Skipped(val name: String, val reason: RegexZipSkipReason) : RegexZipEntry
}

internal sealed interface RegexZipReadResult {
  data class Read(val entries: List<RegexZipEntry>) : RegexZipReadResult

  data class Failed(val reason: RegexSetZipImportFailure) : RegexZipReadResult
}

internal interface RegexZipReader {
  fun read(file: PickedFile): RegexZipReadResult
}

internal expect val regexSetImportModule: Module

class RegexSetZipImporter internal constructor(
  private val reader: RegexZipReader,
  private val repository: RegexSetRepository,
  private val ids: IdFactory,
) {
  suspend fun import(file: PickedFile): RegexSetZipImportResult =
    when (val read = withContext(Dispatchers.IO) { reader.read(file) }) {
      is RegexZipReadResult.Failed -> RegexSetZipImportResult.Failed(read.reason)
      is RegexZipReadResult.Read -> persist(file.name, read.entries)
    }

  private suspend fun persist(fileName: String, entries: List<RegexZipEntry>): RegexSetZipImportResult {
    val parsed = parseRegexZipEntries(entries, ids)
    if (parsed.scripts.isEmpty()) return RegexSetZipImportResult.NoValidScripts(parsed.skipped)
    val set = RegexSet(id = ids.newId(), name = regexSetNameFromZip(fileName), scripts = parsed.scripts)
    return failingAs(::saveFailure) {
      repository.save(set)
      RegexSetZipImportResult.Imported(set, parsed.skipped)
    }
  }

  private fun saveFailure(error: Exception): RegexSetZipImportResult.Failed {
    val reason = if (error.isStorageFull()) {
      RegexSetZipImportFailure.StorageFull
    } else {
      RegexSetZipImportFailure.CouldNotSave
    }
    return RegexSetZipImportResult.Failed(reason)
  }
}

fun regexSetNameFromZip(fileName: String): String {
  val trimmed = fileName.trim()
  val withoutExtension = if (trimmed.endsWith(ZIP_EXTENSION, ignoreCase = true)) {
    trimmed.dropLast(ZIP_EXTENSION.length).trim()
  } else {
    trimmed
  }
  return withoutExtension.ifEmpty { trimmed }.ifEmpty { DEFAULT_SET_NAME }
}

internal data class ParsedRegexZipEntries(
  val scripts: List<RegexScript>,
  val skipped: List<SkippedRegexZipEntry>,
)

internal fun parseRegexZipEntries(entries: List<RegexZipEntry>, ids: IdFactory): ParsedRegexZipEntries {
  val scripts = mutableListOf<RegexScript>()
  val skipped = mutableListOf<SkippedRegexZipEntry>()
  for (entry in entries) {
    when (entry) {
      is RegexZipEntry.Skipped -> skipped += SkippedRegexZipEntry(entry.name, entry.reason)
      is RegexZipEntry.Text -> {
        val script = (parsedElement(entry.text) as? JsonObject)
          ?.let { obj -> RegexScriptJson.fromJsonObject(obj, Uuid.NIL) }
          ?.copy(id = ids.newId())
        if (script != null) {
          scripts += script
        } else {
          skipped += SkippedRegexZipEntry(entry.name, RegexZipSkipReason.NotARegexScript)
        }
      }
    }
  }
  return ParsedRegexZipEntries(scripts, skipped)
}
