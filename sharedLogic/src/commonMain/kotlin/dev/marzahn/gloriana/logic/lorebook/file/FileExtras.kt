package dev.marzahn.gloriana.logic.lorebook.file

import dev.marzahn.gloriana.logic.json.objectAt
import dev.marzahn.gloriana.logic.json.orNone
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal enum class FileExtras(val key: String) {
  WorldInfo("worldInfo"),
  CardBook("characterBook"),
  CardExtensions("characterBookExtensions"),
  ;

  fun of(extra: JsonObject): JsonObject = extra.objectAt(key).orNone()

  fun keeping(keys: Map<String, JsonElement>): Map<String, JsonElement> =
    if (keys.isEmpty()) emptyMap() else mapOf(key to JsonObject(keys))
}
