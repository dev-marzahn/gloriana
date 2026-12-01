package dev.marzahn.gloriana.logic.lorebook.file

import dev.marzahn.gloriana.logic.json.string
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal const val NAME_KEY = "name"
internal const val ENTRIES_KEY = "entries"

internal fun JsonObject.nameOr(fallback: String): String = string(NAME_KEY)?.takeIf { it.isNotBlank() } ?: fallback

internal class FileEntry(val json: JsonObject, val displayIndex: Int?)

internal fun IdFactory.lorebookFrom(
  name: String,
  entries: List<FileEntry>,
  extra: Map<String, JsonElement>,
  fields: (JsonObject) -> LorebookEntryFields,
) = Lorebook(
  id = newId(),
  name = name,
  global = false,
  entries = entries.withIndex()
    .sortedBy { (fileIndex, entry) -> entry.displayIndex ?: fileIndex }
    .map { (_, entry) -> LorebookEntry(newId(), fields(entry.json)) },
  extra = JsonObject(extra),
)
