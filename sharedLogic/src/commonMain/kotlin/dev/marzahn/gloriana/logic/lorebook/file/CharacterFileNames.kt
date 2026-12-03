package dev.marzahn.gloriana.logic.lorebook.file

import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.storage.CharacterNameRow
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.files.fileNameBase
import dev.marzahn.gloriana.logic.json.asBoolean
import dev.marzahn.gloriana.logic.json.asString
import dev.marzahn.gloriana.logic.lorebook.CharacterFilter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.uuid.Uuid

private const val FILTER_EXCLUDE_KEY = "isExclude"
private const val FILTER_NAMES_KEY = "names"
private const val FILTER_TAGS_KEY = "tags"

internal class CharacterFileNames(library: List<CharacterNameRow>) {
  private val fileNames = library.associate { it.id to fileNameBase(it.name) }
  private val idsByKey: Map<String, List<Uuid>> = library
    .flatMap { row -> setOf(matchKey(row.name), matchKey(fileNameBase(row.name))).map { it to row.id } }
    .groupBy({ it.first }, { it.second })

  fun filterJson(filter: CharacterFilter): JsonObject = JsonObject(
    mapOf(
      FILTER_EXCLUDE_KEY to JsonPrimitive(filter.exclude),
      FILTER_NAMES_KEY to texts(filter.characterIds.mapNotNull(fileNames::get)),
      FILTER_TAGS_KEY to texts(filter.tags),
    ),
  )

  fun filterOf(element: JsonElement?): CharacterFilter? = (element as? JsonObject)?.let { filter ->
    CharacterFilter(
      characterIds = textsOf(filter[FILTER_NAMES_KEY]).flatMap { idsByKey[matchKey(it)].orEmpty() }.distinct(),
      tags = textsOf(filter[FILTER_TAGS_KEY]),
      exclude = filter[FILTER_EXCLUDE_KEY].asBoolean() ?: false,
    )
  }
}

internal suspend fun CharacterLookup.fileNames() = CharacterFileNames(names())

private fun texts(values: List<String>) = JsonArray(values.map(::JsonPrimitive))

private fun textsOf(element: JsonElement?): List<String> =
  (element as? JsonArray)?.mapNotNull { it.asString() }.orEmpty()
