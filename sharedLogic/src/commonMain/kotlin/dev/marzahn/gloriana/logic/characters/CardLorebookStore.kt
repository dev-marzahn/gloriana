package dev.marzahn.gloriana.logic.characters

import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

internal data class FileLorebook(val book: JsonObject, val characterName: String)

internal interface CardLorebookStore {
  suspend fun onUpdate(characterId: Uuid, kept: FileLorebook?, fromFile: FileLorebook?): LorebooksOnUpdate

  suspend fun attachFromFile(characterId: Uuid, fromFile: FileLorebook)

  suspend fun cardBook(characterId: Uuid): JsonObject?
}
