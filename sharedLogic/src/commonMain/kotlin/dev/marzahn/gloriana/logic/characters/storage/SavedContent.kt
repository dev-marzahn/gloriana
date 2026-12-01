package dev.marzahn.gloriana.logic.characters.storage

import dev.marzahn.gloriana.logic.characters.SavedValues
import dev.marzahn.gloriana.logic.characters.card.CREATION_DATE_KEY
import dev.marzahn.gloriana.logic.characters.card.CardJsonReader
import dev.marzahn.gloriana.logic.characters.card.CardJsonWriter
import dev.marzahn.gloriana.logic.characters.card.CardToKeep
import dev.marzahn.gloriana.logic.characters.card.MODIFICATION_DATE_KEY
import dev.marzahn.gloriana.logic.characters.card.TAGS_KEY
import dev.marzahn.gloriana.logic.storage.StoredJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MILLIS_PER_SECOND = 1_000

internal enum class SaveKind(private val dateKeys: List<String>) {
  Edit(listOf(MODIFICATION_DATE_KEY)),
  New(listOf(CREATION_DATE_KEY, MODIFICATION_DATE_KEY)),
  ;

  fun dates(now: Long): Map<String, JsonElement> = dateKeys.associateWith { JsonPrimitive(now / MILLIS_PER_SECOND) }
}

internal fun SavedValues.row(kind: SaveKind, verbatim: JsonObject, now: Long): CharacterRowContent {
  val tags = editedTags?.let { mapOf(TAGS_KEY to JsonArray(it.map(::JsonPrimitive))) }.orEmpty()
  val card = CardJsonWriter.keptAfterSave(CardToKeep(fields, pronouns, verbatim, kind.dates(now) + tags))
  return CharacterRowContent(
    fields = fields,
    avatar = avatar,
    pronouns = pronouns,
    kept = CardJsonReader.keptFields(card),
    cardJson = StoredJson.encodeToString(card),
  )
}
