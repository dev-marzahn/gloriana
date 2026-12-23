package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.json.parsedElement
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal const val PLAIN_HOST_MESSAGE_MAX_CHARACTERS = 300

private val WhiteSpaceRun = Regex("\\s+")

private val MessagePaths = listOf(listOf("error", "message"), listOf("message"), listOf("detail"), listOf("error"))

internal fun hostMessageOf(body: String, scrubbed: (String) -> String): String? {
  val trimmed = body.trim()
  val json = parsedElement(trimmed)?.takeUnless { it is JsonPrimitive }
  val words = when {
    json != null -> (json as? JsonObject)?.firstMessage()
    trimmed.startsWith('<') || trimmed.length > PLAIN_HOST_MESSAGE_MAX_CHARACTERS -> null
    else -> trimmed
  }
  return words?.let(scrubbed)?.replace(WhiteSpaceRun, " ")?.trim()?.takeIf { it.isNotEmpty() }
}

private fun JsonObject.firstMessage(): String? = MessagePaths.firstNotNullOfOrNull { path -> stringAt(path) }

private fun JsonObject.stringAt(path: List<String>): String? {
  val found = path.fold<String, JsonElement?>(this) { element, key -> (element as? JsonObject)?.get(key) }
  return (found as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
}
