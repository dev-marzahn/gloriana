package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.storage.StoredJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val MILLIS_THRESHOLD = 10_000_000_000L
private const val MILLIS_PER_SECOND = 1000L

internal sealed interface TavoMapResult<out T> {
  data class Mapped<T>(val value: T) : TavoMapResult<T>

  data class Failed(val reason: TavoItemFailure) : TavoMapResult<Nothing>
}

internal class TavoMappingException(val reason: TavoItemFailure) : RuntimeException()

internal inline fun <T> mappingTavo(block: () -> T): TavoMapResult<T> = try {
  TavoMapResult.Mapped(block())
} catch (error: TavoMappingException) {
  TavoMapResult.Failed(error.reason)
}

internal fun TavoCharacterRow.toCardJsonBytes(): ByteArray {
  val extensions = extensionsJson.takeIf { it.isNotBlank() }?.let(::parsedElement) as? JsonObject
  val multilingual = creatorNotesMultilingualJson.takeIf { it.isNotBlank() }?.let(::parsedElement) as? JsonObject
  val root = buildJsonObject {
    put("spec", "chara_card_v3")
    put("spec_version", "3.0")
    putJsonObject("data") {
      put("name", name)
      put("nickname", nickname)
      put("description", description)
      put("personality", personality)
      put("scenario", scenario)
      put("first_mes", firstMessage)
      put("mes_example", exampleMessages)
      put("creator", creator)
      put("character_version", characterVersion)
      put("creator_notes", creatorNotes)
      put("system_prompt", systemPrompt)
      put("post_history_instructions", postHistoryInstructions)
      put("alternate_greetings", stringArray(alternateGreetings))
      put("group_only_greetings", stringArray(groupOnlyGreetings))
      put("tags", stringArray(tags))
      put("source", stringArray(source))
      creationDate?.let { put("creation_date", toUnixSeconds(it)) }
      modificationDate?.let { put("modification_date", toUnixSeconds(it)) }
      if (multilingual != null) put("creator_notes_multilingual", multilingual)
      if (extensions != null) put("extensions", extensions)
    }
  }
  return StoredJson.encodeToString(root).encodeToByteArray()
}

internal fun TavoCharacterRow.worldLorebookName(): String? {
  val extensions = extensionsJson.takeIf { it.isNotBlank() }?.let(::parsedElement) as? JsonObject ?: return null
  return extensions.stringOrNull("world")?.trim()?.takeIf { it.isNotEmpty() }
}

private fun stringArray(items: List<String>) = buildJsonArray { items.forEach { add(JsonPrimitive(it)) } }

private fun toUnixSeconds(value: Long): Long = if (value > MILLIS_THRESHOLD) value / MILLIS_PER_SECOND else value

internal fun JsonObject.stringOrNull(key: String): String? =
  (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.promptRole(key: String): PromptRole {
  val raw = stringOrNull(key).orEmpty().ifEmpty { return PromptRole.System }
  return PromptRole.of(raw) ?: throw TavoMappingException(TavoItemFailure.UnknownEnumValue(key, raw))
}

internal fun JsonObject.boolOrNull(key: String): Boolean? =
  (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.booleanOrNull

internal fun JsonObject.intOrNull(key: String): Int? =
  (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.intOrNull

internal fun JsonObject.stringList(key: String): List<String> =
  (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
