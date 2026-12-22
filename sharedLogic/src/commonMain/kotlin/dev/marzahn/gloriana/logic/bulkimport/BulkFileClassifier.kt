package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.app.FallbackLog
import dev.marzahn.gloriana.logic.app.causeChain
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.CardFileRead
import dev.marzahn.gloriana.logic.characters.CardReader
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.ImportedCard
import dev.marzahn.gloriana.logic.characters.SizeLimit
import dev.marzahn.gloriana.logic.characters.card.CardJsonRead
import dev.marzahn.gloriana.logic.characters.card.CardJsonReader
import dev.marzahn.gloriana.logic.files.JSON_FILE_LIMIT_BYTES
import dev.marzahn.gloriana.logic.files.LimitedRead
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.readWithin
import dev.marzahn.gloriana.logic.files.utf8Text
import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.file.CharacterFileNames
import dev.marzahn.gloriana.logic.lorebook.file.LorebookFileRead
import dev.marzahn.gloriana.logic.lorebook.file.LorebookJson
import dev.marzahn.gloriana.logic.presets.file.PresetFileRead
import dev.marzahn.gloriana.logic.presets.file.PresetJsonReader
import dev.marzahn.gloriana.logic.presets.presetName
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJson
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJsonRead
import dev.marzahn.gloriana.logic.regexscripts.import.RegexSetZipImportFailure
import dev.marzahn.gloriana.logic.regexscripts.import.RegexZipReadResult
import dev.marzahn.gloriana.logic.regexscripts.import.RegexZipReader
import dev.marzahn.gloriana.logic.regexscripts.import.RegexZipSkipReason
import dev.marzahn.gloriana.logic.regexscripts.import.SkippedRegexZipEntry
import dev.marzahn.gloriana.logic.regexscripts.import.parseRegexZipEntries
import dev.marzahn.gloriana.logic.regexscripts.import.regexSetNameFromZip
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.serialization.json.JsonObject

private const val CHARX_EXTENSION = ".charx"
private const val JSON_EXTENSION = ".json"
private val EMPTY_CHARACTER_NAMES = CharacterFileNames(emptyList())

internal sealed interface BulkReadItem : AutoCloseable {
  val path: String

  override fun close() = Unit

  data class CharacterCard(override val path: String, val card: ImportedCard) : BulkReadItem {
    override fun close() = card.close()
  }

  data class LorebookItem(override val path: String, val lorebook: Lorebook) : BulkReadItem

  data class PresetItem(override val path: String, val name: String, val read: PresetFileRead.Read) : BulkReadItem

  data class LooseRegexScripts(override val path: String, val scripts: List<RegexScript>) : BulkReadItem

  data class RegexZipSet(
    override val path: String,
    val name: String,
    val scripts: List<RegexScript>,
    val skippedEntries: List<SkippedRegexZipEntry> = emptyList(),
  ) : BulkReadItem

  data class Skipped(
    override val path: String,
    val name: String,
    val kind: BulkItemKind,
    val reason: BulkSkipReason,
  ) : BulkReadItem

  data class Failed(
    override val path: String,
    val kind: BulkItemKind?,
    val reason: BulkFileFailure,
  ) : BulkReadItem
}

internal class BulkFileClassifier(
  private val cardReader: CardReader,
  private val regexZipReader: RegexZipReader,
  private val presetReader: PresetJsonReader,
  private val ids: IdFactory,
) {
  suspend fun read(entry: BulkSourceEntry): BulkReadItem = if (entry.oversizedEntry) {
    BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.TooLarge(BulkSizeLimit.ZipEntrySize))
  } else {
    failingAs({ error -> classifyReadException(entry.relativePath, error) }) {
      classify(entry)
    }
  }

  private fun classify(entry: BulkSourceEntry): BulkReadItem = when (sniffFileKind(entry.file)) {
    SniffedKind.Unavailable -> BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.CantBeOpened)
    SniffedKind.Png -> readCardOnly(entry)
    SniffedKind.Zip -> readZipEntry(entry)
    SniffedKind.Json -> readJsonEntry(entry)
    SniffedKind.Other -> BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.NotSupported)
  }

  private fun readCardOnly(entry: BulkSourceEntry): BulkReadItem = when (val read = cardReader.read(entry.file)) {
    is CardFileRead.Card -> BulkReadItem.CharacterCard(entry.relativePath, read.card)
    is CardFileRead.Failed -> mapCardFailure(entry.relativePath, read.reason)
  }

  private fun readZipEntry(entry: BulkSourceEntry): BulkReadItem = when (val read = cardReader.read(entry.file)) {
    is CardFileRead.Card -> BulkReadItem.CharacterCard(entry.relativePath, read.card)
    is CardFileRead.Failed -> if (
      read.reason == ImportFailure.NotACharacterCard &&
      !entry.file.name.endsWith(CHARX_EXTENSION, ignoreCase = true)
    ) {
      readRegexZip(entry)
    } else {
      mapCardFailure(entry.relativePath, read.reason)
    }
  }

  private fun readRegexZip(entry: BulkSourceEntry): BulkReadItem = when (val read = regexZipReader.read(entry.file)) {
    is RegexZipReadResult.Failed -> BulkReadItem.Failed(
      entry.relativePath,
      BulkItemKind.RegexSet,
      read.reason.toBulkFailure(),
    )
    is RegexZipReadResult.Read -> {
      val parsed = parseRegexZipEntries(read.entries, ids)
      if (parsed.scripts.isEmpty()) {
        BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.NotSupported)
      } else {
        BulkReadItem.RegexZipSet(
          path = entry.relativePath,
          name = regexSetNameFromZip(entry.file.name),
          scripts = parsed.scripts,
          skippedEntries = parsed.skipped,
        )
      }
    }
  }

  private fun readJsonEntry(entry: BulkSourceEntry): BulkReadItem {
    val opened = entry.file.open()
    return if (opened !is OpenedFile.Opened) {
      BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.CantBeOpened)
    } else {
      when (val bytes = opened.source.use { source -> readWithin(JSON_FILE_LIMIT_BYTES, source::read) }) {
        LimitedRead.TooLarge ->
          BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.TooLarge(BulkSizeLimit.JsonFile))
        is LimitedRead.Read -> decodeAndClassifyJson(entry, bytes.bytes)
      }
    }
  }

  private fun decodeAndClassifyJson(entry: BulkSourceEntry, raw: ByteArray): BulkReadItem {
    val text = utf8Text(raw)
    return if (text == null) {
      BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.Damaged(DamagedAs.Json))
    } else {
      classifyCardOrOtherJson(entry, raw, text)
    }
  }

  private fun classifyCardOrOtherJson(entry: BulkSourceEntry, raw: ByteArray, text: String): BulkReadItem =
    when (CardJsonReader.read(text)) {
      is CardJsonRead.Card -> when (val read = cardReader.readWithCardJson(raw, avatarFile = null)) {
        is CardFileRead.Card -> BulkReadItem.CharacterCard(entry.relativePath, read.card)
        is CardFileRead.Failed -> mapCardFailure(entry.relativePath, read.reason)
      }
      CardJsonRead.Damaged ->
        BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.Damaged(DamagedAs.Json))
      CardJsonRead.NotACard -> classifyNonCardJson(entry, text)
    }

  private fun classifyNonCardJson(entry: BulkSourceEntry, text: String): BulkReadItem =
    when (val lorebook = LorebookJson.read(text, jsonFileBaseName(entry.file.name), ids, EMPTY_CHARACTER_NAMES)) {
      is LorebookFileRead.Read -> BulkReadItem.LorebookItem(entry.relativePath, lorebook.lorebook)
      LorebookFileRead.Damaged ->
        BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.Damaged(DamagedAs.Json))
      LorebookFileRead.NotALorebook -> classifyPresetOrRegexJson(entry, text)
    }

  private fun classifyPresetOrRegexJson(entry: BulkSourceEntry, text: String): BulkReadItem =
    when (val preset = presetReader.read(text)) {
      is PresetFileRead.Read -> BulkReadItem.PresetItem(entry.relativePath, presetName(entry.file.name), preset)
      PresetFileRead.Damaged ->
        BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.Damaged(DamagedAs.Json))
      PresetFileRead.NotAPreset -> classifyRegexOrSkippedJson(entry, text)
    }

  private fun classifyRegexOrSkippedJson(entry: BulkSourceEntry, text: String): BulkReadItem =
    when (val regex = RegexScriptJson.parse(text, ids::newId)) {
      is RegexScriptJsonRead.Parsed -> BulkReadItem.LooseRegexScripts(entry.relativePath, regex.scripts)
      RegexScriptJsonRead.NotRegexScripts -> {
        val root = parsedElement(text) as? JsonObject
        if (root != null && isUnsupportedThemeJson(root)) {
          BulkReadItem.Skipped(
            path = entry.relativePath,
            name = entry.file.name,
            kind = BulkItemKind.Theme,
            reason = BulkSkipReason.UnsupportedKind,
          )
        } else {
          BulkReadItem.Failed(entry.relativePath, kind = null, BulkFileFailure.NotSupported)
        }
      }
    }
}

private fun classifyReadException(path: String, error: Exception): BulkReadItem =
  BulkReadItem.Failed(path, kind = null, reason = zipEntryProblem(error) ?: recordedReadFailure(error))

private fun zipEntryProblem(error: Exception): BulkFileFailure? = error.causeChain().firstNotNullOfOrNull { cause ->
  when (cause) {
    is BulkZipEntryUnsafeException -> BulkFileFailure.Unsafe
    is BulkZipEntryDamagedException -> BulkFileFailure.Damaged(DamagedAs.Zip)
    else -> null
  }
}

private fun recordedReadFailure(error: Exception): BulkFileFailure {
  FallbackLog.record(error)
  return if (error.isStorageFull()) BulkFileFailure.StorageFull else BulkFileFailure.CantBeOpened
}

internal fun SizeLimit.toBulkSizeLimit(): BulkSizeLimit = when (this) {
  SizeLimit.CardJson -> BulkSizeLimit.CardJson
  SizeLimit.ZipEntryCount -> BulkSizeLimit.ZipEntryCount
  SizeLimit.ZipEntrySize -> BulkSizeLimit.ZipEntrySize
}

internal fun RegexZipSkipReason.toBulkFailure(): BulkFileFailure = when (this) {
  RegexZipSkipReason.NotARegexScript -> BulkFileFailure.NotSupported
  RegexZipSkipReason.TooLarge -> BulkFileFailure.TooLarge(BulkSizeLimit.JsonFile)
  RegexZipSkipReason.Unsafe -> BulkFileFailure.Unsafe
  RegexZipSkipReason.Damaged -> BulkFileFailure.Damaged(DamagedAs.Json)
}

private fun mapCardFailure(path: String, reason: ImportFailure): BulkReadItem.Failed {
  val (kind, mapped) = when (reason) {
    ImportFailure.CantBeOpened -> null to BulkFileFailure.CantBeOpened
    is ImportFailure.Damaged -> BulkItemKind.Character to BulkFileFailure.Damaged(reason.readAs)
    ImportFailure.NotACharacterCard -> null to BulkFileFailure.NotSupported
    is ImportFailure.TooLarge -> BulkItemKind.Character to BulkFileFailure.TooLarge(reason.limit.toBulkSizeLimit())
    ImportFailure.Unsafe -> BulkItemKind.Character to BulkFileFailure.Unsafe
    ImportFailure.StorageFull -> BulkItemKind.Character to BulkFileFailure.StorageFull
    ImportFailure.CouldNotSave -> BulkItemKind.Character to BulkFileFailure.CouldNotSave
  }
  return BulkReadItem.Failed(path, kind, mapped)
}

private fun RegexSetZipImportFailure.toBulkFailure(): BulkFileFailure = when (this) {
  RegexSetZipImportFailure.CantBeOpened -> BulkFileFailure.CantBeOpened
  RegexSetZipImportFailure.Damaged -> BulkFileFailure.Damaged(DamagedAs.Zip)
  RegexSetZipImportFailure.Unsafe -> BulkFileFailure.Unsafe
  RegexSetZipImportFailure.StorageFull -> BulkFileFailure.StorageFull
  RegexSetZipImportFailure.CouldNotSave -> BulkFileFailure.CouldNotSave
}

private fun jsonFileBaseName(fileName: String): String {
  val trimmed = fileName.trim()
  return if (trimmed.endsWith(JSON_EXTENSION, ignoreCase = true)) {
    trimmed.dropLast(JSON_EXTENSION.length).trim().ifEmpty { trimmed }
  } else {
    trimmed
  }
}

private fun isUnsupportedThemeJson(root: JsonObject): Boolean =
  "tavoThemeVersion" in root ||
    ("themeName" in root && "accentHex" in root) ||
    ("main_text_color" in root && "blur_tint_color" in root)
