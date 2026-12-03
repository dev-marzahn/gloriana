package dev.marzahn.gloriana.logic.connection.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal const val PLAIN_HOST_MESSAGE_MAX_CHARACTERS = 300

private val WhiteSpaceRun = Regex("\\s+")

private val MessagePaths = listOf(listOf("error", "message"), listOf("message"), listOf("detail"), listOf("error"))

internal fun hostMessageOf(body: String): String? {
  val trimmed = body.trim()
  val json = jsonOrNull(trimmed)
  val words = when {
    json != null -> (json as? JsonObject)?.firstMessage()
    trimmed.startsWith('<') || trimmed.length > PLAIN_HOST_MESSAGE_MAX_CHARACTERS -> null
    else -> trimmed
  }
  return words?.replace(WhiteSpaceRun, " ")?.trim()?.takeIf { it.isNotEmpty() }
}

private fun jsonOrNull(text: String): JsonElement? =
  runCatching { Json.parseToJsonElement(text) }.getOrNull()?.takeUnless { it is JsonPrimitive }

private fun JsonObject.firstMessage(): String? = MessagePaths.firstNotNullOfOrNull { path -> stringAt(path) }

private fun JsonObject.stringAt(path: List<String>): String? {
  val found = path.fold<String, JsonElement?>(this) { element, key -> (element as? JsonObject)?.get(key) }
  return (found as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
}
