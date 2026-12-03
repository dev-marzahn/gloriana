package dev.marzahn.gloriana.logic.lorebook.file

import dev.marzahn.gloriana.logic.json.asLiteral
import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

private const val STALE_CARD_COPY_KEY = "originalData"
private const val UID_KEY = "uid"
private const val DISPLAY_INDEX_KEY = "displayIndex"

private val ownedEntryKeys = ENTRY_FIELDS.map { it.worldInfoKey }.toSet() + UID_KEY + DISPLAY_INDEX_KEY

internal sealed interface LorebookFileRead {
  data class Read(val lorebook: Lorebook) : LorebookFileRead

  data object Damaged : LorebookFileRead

  data object NotALorebook : LorebookFileRead
}

internal object LorebookJson {
  fun read(text: String, fallbackName: String, ids: IdFactory, names: CharacterFileNames): LorebookFileRead =
    when (val root = parsedElement(text)) {
      null -> LorebookFileRead.Damaged
      is JsonObject -> (root[ENTRIES_KEY] as? JsonObject)
        ?.let { entries -> LorebookFileRead.Read(ids.lorebook(root, entries, fallbackName, names)) }
        ?: LorebookFileRead.NotALorebook
      else -> LorebookFileRead.NotALorebook
    }

  fun write(lorebook: Lorebook, names: CharacterFileNames): String =
    Json.encodeToString(JsonObject.serializer(), toJson(lorebook, names))

  private fun IdFactory.lorebook(
    root: JsonObject,
    entries: JsonObject,
    fallbackName: String,
    names: CharacterFileNames,
  ) = lorebookFrom(
    name = root.nameOr(fallbackName),
    entries = entries.values.filterIsInstance<JsonObject>()
      .map { FileEntry(it, it[DISPLAY_INDEX_KEY].asLiteral()?.intOrNull) },
    extra = FileExtras.WorldInfo.keeping(root - ENTRIES_KEY - NAME_KEY - STALE_CARD_COPY_KEY),
    fields = { entry -> entryFields(entry, names) },
  )

  private fun entryFields(entry: JsonObject, names: CharacterFileNames): LorebookEntryFields {
    val start = LorebookEntryFields(extra = JsonObject(FileExtras.WorldInfo.keeping(entry - ownedEntryKeys)))
    return ENTRY_FIELDS.fold(start) { fields, field -> field.readWorldInfo(fields, entry[field.worldInfoKey], names) }
  }

  private fun toJson(lorebook: Lorebook, names: CharacterFileNames): JsonObject {
    val entries = lorebook.entries.withIndex()
      .associate { (index, entry) -> index.toString() to entryJson(index, entry, names) }
    return JsonObject(
      FileExtras.WorldInfo.of(lorebook.extra) + (NAME_KEY to JsonPrimitive(lorebook.name)) +
        (ENTRIES_KEY to JsonObject(entries)),
    )
  }

  private fun entryJson(index: Int, entry: LorebookEntry, names: CharacterFileNames) = JsonObject(
    FileExtras.WorldInfo.of(entry.fields.extra) +
      ENTRY_FIELDS.associate { it.worldInfoKey to it.worldInfoValue(entry.fields, names) } +
      mapOf(UID_KEY to JsonPrimitive(index), DISPLAY_INDEX_KEY to JsonPrimitive(index)),
  )
}
