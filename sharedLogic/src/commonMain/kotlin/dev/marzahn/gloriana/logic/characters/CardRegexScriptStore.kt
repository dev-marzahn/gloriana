package dev.marzahn.gloriana.logic.characters

import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

internal interface CardRegexScriptStore {
  suspend fun attachFromFile(characterId: Uuid, scripts: List<JsonObject>)

  suspend fun cardScripts(characterId: Uuid): List<JsonObject>

  companion object {
    val None = object : CardRegexScriptStore {
      override suspend fun attachFromFile(characterId: Uuid, scripts: List<JsonObject>) = Unit

      override suspend fun cardScripts(characterId: Uuid): List<JsonObject> = emptyList()
    }
  }
}
