package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.json.long
import dev.marzahn.gloriana.logic.json.parsedObject
import dev.marzahn.gloriana.logic.json.string
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

data class HostModel(val id: String, val name: String?, val contextSize: Int?)

private val noListStatuses: Set<HttpStatusCode> =
  setOf(HttpStatusCode.NotFound, HttpStatusCode.MethodNotAllowed, HttpStatusCode.NotImplemented)

private val nameKeys = listOf("display_name", "name")

private val contextSizeKeys =
  listOf("context_length", "context_window", "max_context_length", "max_model_len", "max_input_tokens")

internal fun modelListFailure(error: ModelApiError): ProbeResult<List<HostModel>> =
  if (error is ModelApiError.HostError && noListStatuses.any { it.value == error.status }) {
    ProbeResult.Done(emptyList())
  } else {
    ProbeResult.Failed(error)
  }

internal fun modelListOf(text: String, scrubber: Scrubber): ProbeResult<List<HostModel>> {
  val entries = parsedObject(text)?.get("data") as? JsonArray
    ?: return ProbeResult.Failed(ModelApiError.HostError(status = null, body = scrubber.scrub(text)))
  val models = entries.filterIsInstance<JsonObject>().mapNotNull(::hostModel)
  return ProbeResult.Done(models.distinctBy { it.id })
}

private fun hostModel(entry: JsonObject): HostModel? {
  val id = entry.string("id")?.takeIf(String::isNotBlank) ?: return null
  return HostModel(id = id, name = displayName(entry, id), contextSize = contextSize(entry))
}

private fun displayName(entry: JsonObject, id: String): String? =
  nameKeys.firstNotNullOfOrNull { key -> entry.string(key)?.trim()?.takeIf { it.isNotEmpty() && it != id } }

private fun contextSize(entry: JsonObject): Int? =
  contextSizeKeys.firstNotNullOfOrNull { key -> entry.long(key)?.takeIf { it in 1..Int.MAX_VALUE }?.toInt() }
