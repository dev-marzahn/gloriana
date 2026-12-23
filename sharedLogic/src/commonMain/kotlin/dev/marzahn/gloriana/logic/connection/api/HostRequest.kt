package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.withoutPadding
import dev.marzahn.gloriana.logic.keys.HeaderName
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.http.parseUrl
import kotlinx.serialization.json.JsonObject

internal class HostHeader(val name: HeaderName, val value: String)

internal class OpenedConnection(val fields: ConnectionFields, val key: String?, val headers: List<HostHeader>)

internal class HostRequest(
  val method: HttpMethod,
  val url: Url,
  val headers: List<HostHeader>,
  val body: JsonObject?,
  val timeoutSeconds: Int,
  val scrubber: Scrubber,
)

private val schemesOfAnyHeader = setOf("bearer", "basic", "token")

private fun secretsIn(header: HostHeader): List<String> {
  val value = withoutPadding(header.value)
  val scheme = value.substringBefore(' ', missingDelimiterValue = "")
  val holdsACredential = header.name == AuthorizationHeader || scheme.lowercase() in schemesOfAnyHeader
  return if (holdsACredential) listOf(value, withoutPadding(value.removePrefix(scheme))) else listOf(value)
}

internal fun headersWith(own: List<HostHeader>, custom: List<HostHeader>): List<HostHeader> {
  val replaced = custom.mapTo(HashSet(), HostHeader::name)
  return own.filterNot { it.name in replaced } + custom
}

internal fun hostRequest(
  connection: OpenedConnection,
  method: HttpMethod,
  target: String,
  body: JsonObject?,
): HostRequest? {
  val adapter = connection.fields.format.adapter
  val url = parseUrl(addressOf(connection.fields.baseUrl, target)) ?: return null
  val keyAndCustomHeaders =
    headersWith(listOfNotNull(connection.key?.let { adapter.keyHeader(it) }), connection.headers)
  return HostRequest(
    method = method,
    url = url,
    headers = headersWith(adapter.fixedHeaders, keyAndCustomHeaders),
    body = body,
    timeoutSeconds = connection.fields.timeoutSeconds,
    scrubber = Scrubber(keyAndCustomHeaders.flatMap(::secretsIn).toSet()),
  )
}
