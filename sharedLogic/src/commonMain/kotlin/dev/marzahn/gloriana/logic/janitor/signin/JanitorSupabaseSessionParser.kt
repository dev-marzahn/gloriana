package dev.marzahn.gloriana.logic.janitor.signin

import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.janitorJson
import io.ktor.http.Url
import io.ktor.http.decodeURLQueryComponent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

private const val SUPABASE_COOKIE_PREFIX = "sb-"
private const val SUPABASE_COOKIE_MARKER = "-auth-token"
private const val BASE64_VALUE_PREFIX = "base64-"
private const val JWT_PARTS_COUNT = 3
private val SIGN_IN_PATHS = setOf("/login", "/register", "/signup")
private val ALLOWED_WEB_SCHEMES = setOf("http", "https", "about")
private const val ABOUT_BLANK_URL = "about:blank"

object JanitorSupabaseSessionParser {
  val SessionReadScript: String =
    """
    (function() {
      try {
        var store = window.localStorage;
        if (!store) return null;
        var keys = Object.keys(store);
        for (var i = 0; i < keys.length; i++) {
          var key = keys[i];
          if ((key.indexOf('sb-') === 0 && key.indexOf('-auth-token') !== -1) || key === 'supabase.auth.token') {
            var raw = store.getItem(key);
            if (!raw) continue;
            var parsed;
            try {
              parsed = JSON.parse(raw);
            } catch (parseErr) {
              continue;
            }
            var session = parsed && parsed.currentSession ? parsed.currentSession : parsed;
            if (session && typeof session.access_token === 'string' && session.access_token.length > 0) {
              return JSON.stringify({
                access_token: session.access_token,
                expires_at: typeof session.expires_at === 'number' ? session.expires_at : null
              });
            }
          }
        }
      } catch (e) {}
      return null;
    })();
    """.trimIndent()

  fun isAllowedNavigationScheme(url: String): Boolean {
    val scheme = url.substringBefore(':', missingDelimiterValue = "").trim().lowercase()
    return scheme in ALLOWED_WEB_SCHEMES
  }

  fun allowedNavigationTargetOrNull(url: String?): String? =
    url?.trim()
      ?.takeIf { it.isNotEmpty() && !it.equals(ABOUT_BLANK_URL, ignoreCase = true) }
      ?.takeIf(::isAllowedNavigationScheme)

  fun isSettledSignedInUrl(url: String, apiBaseUrl: String): Boolean {
    val parsed = runCatching { Url(url) }.getOrNull()
    val base = runCatching { Url(apiBaseUrl) }.getOrNull()
    return parsed != null && base != null && isSameOrigin(parsed, base) && isSignedInPath(parsed.encodedPath)
  }

  fun parseFromUrlFragment(url: String, apiBaseUrl: String): JanitorSession? {
    val parsed = runCatching { Url(url) }.getOrNull()
    val base = runCatching { Url(apiBaseUrl) }.getOrNull()
    val fragment = parsed?.takeIf { base != null && isSameOrigin(it, base) }?.fragment?.takeIf(String::isNotBlank)
    val params = fragment?.split('&')?.mapNotNull(::splitFragmentParam)?.toMap().orEmpty()
    val token = params["access_token"]?.takeIf(String::isNotBlank)
    val expiresAt = token?.let { params["expires_at"]?.toLongOrNull()?.takeIf { exp -> exp > 0L } ?: extractJwtExp(it) }
    return if (token != null && expiresAt != null) JanitorSession(token, expiresAt) else null
  }

  fun parseFromCookieHeader(cookieHeader: String?): JanitorSession? {
    val cookies = cookieHeader
      ?.takeIf(String::isNotBlank)
      ?.split(';')
      ?.mapNotNull(::splitCookiePair)
      ?.toMap()
      ?: return null
    return parseFromCookies(cookies)
  }

  fun parseFromCookies(cookies: Map<String, String>): JanitorSession? {
    val grouped = linkedMapOf<String, MutableList<Pair<Int, String>>>()
    cookies.entries
      .mapNotNull { (name, value) -> parseSupabaseCookieKey(name)?.let { (base, idx) -> Triple(base, idx, value) } }
      .forEach { (base, idx, value) -> grouped.getOrPut(base) { mutableListOf() }.add(idx to value) }
    return grouped.values.firstNotNullOfOrNull(::parseCookieChunks)
  }

  fun parseFromScriptResult(rawResult: String?): JanitorSession? {
    val trimmed = rawResult?.trim()
      ?.takeIf { it.isNotEmpty() && it != "null" && it != "undefined" }
      ?: return null
    val unwrapped = runCatching {
      when (val element = janitorJson.parseToJsonElement(trimmed)) {
        is JsonPrimitive -> element.contentOrNull
        is JsonObject -> element.toString()
        else -> null
      }
    }.getOrNull() ?: trimmed
    return parseRawSessionValue(unwrapped)
  }
}

private fun isSameOrigin(parsed: Url, base: Url): Boolean =
  parsed.protocol == base.protocol &&
    parsed.host.equals(base.host, ignoreCase = true) &&
    parsed.port == base.port

private fun isSignedInPath(encodedPath: String): Boolean {
  val path = encodedPath.trimEnd('/').ifEmpty { "/" }.lowercase()
  return path !in SIGN_IN_PATHS && !path.startsWith("/login/") && !path.startsWith("/auth/")
}

private fun splitFragmentParam(part: String): Pair<String, String>? {
  val separator = part.indexOf('=')
  if (separator <= 0) return null
  val rawKey = part.substring(0, separator)
  val rawValue = part.substring(separator + 1)
  val key = runCatching { rawKey.decodeURLQueryComponent(plusIsSpace = false) }.getOrDefault(rawKey).trim()
  val value = runCatching { rawValue.decodeURLQueryComponent(plusIsSpace = false) }.getOrDefault(rawValue).trim()
  return key.takeIf(String::isNotEmpty)?.let { it to value }
}

private fun splitCookiePair(part: String): Pair<String, String>? {
  val separator = part.indexOf('=')
  if (separator <= 0) return null
  val name = part.substring(0, separator).trim()
  val value = part.substring(separator + 1).trim()
  return name.takeIf(String::isNotEmpty)?.let { it to value }
}

private fun parseSupabaseCookieKey(name: String): Pair<String, Int>? {
  val markerEnd = name.indexOf(SUPABASE_COOKIE_MARKER).takeIf { name.startsWith(SUPABASE_COOKIE_PREFIX) && it > 0 }
    ?: return null
  val baseName = name.substring(0, markerEnd + SUPABASE_COOKIE_MARKER.length)
  val suffix = name.substring(baseName.length)
  val chunkIndex = when {
    suffix.isEmpty() -> -1
    suffix.startsWith('.') -> suffix.substring(1).toIntOrNull()
    else -> null
  }
  return chunkIndex?.let { baseName to it }
}

private fun parseCookieChunks(chunks: List<Pair<Int, String>>): JanitorSession? {
  val exact = chunks.firstOrNull { it.first == -1 }?.second?.let(::parseRawSessionValue)
  return exact ?: chunks
    .filter { it.first >= 0 }
    .sortedBy { it.first }
    .joinToString(separator = "") { it.second }
    .takeIf(String::isNotEmpty)
    ?.let(::parseRawSessionValue)
}

private fun parseRawSessionValue(raw: String): JanitorSession? {
  val decodedUrl = runCatching { raw.decodeURLQueryComponent(plusIsSpace = false) }.getOrDefault(raw)
  return listOf(decodedUrl, raw).distinct().firstNotNullOfOrNull { candidate ->
    val jsonText = if (candidate.startsWith(BASE64_VALUE_PREFIX)) {
      decodeBase64Payload(candidate.removePrefix(BASE64_VALUE_PREFIX))
    } else {
      candidate
    }
    jsonText?.let(::parseSessionJson)
  }
}

private fun parseSessionJson(jsonText: String): JanitorSession? =
  runCatching { janitorJson.parseToJsonElement(jsonText) }.getOrNull()?.let(::extractSession)

private fun extractSession(element: JsonElement): JanitorSession? = when (element) {
  is JsonObject -> {
    val source = (element["currentSession"] as? JsonObject) ?: element
    val token = (source["access_token"] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
    val expiresAt = token?.let { (source["expires_at"] as? JsonPrimitive)?.longOrNull ?: extractJwtExp(it) }
    if (token != null && expiresAt != null && expiresAt > 0L) JanitorSession(token, expiresAt) else null
  }
  is JsonArray -> {
    val token = (element.firstOrNull() as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
    val expiresAt = token?.let(::extractJwtExp)
    if (token != null && expiresAt != null && expiresAt > 0L) JanitorSession(token, expiresAt) else null
  }
  else -> null
}

private fun extractJwtExp(jwt: String): Long? = jwt.split('.')
  .takeIf { it.size == JWT_PARTS_COUNT }
  ?.let { decodeBase64Payload(it[1]) }
  ?.let { runCatching { janitorJson.parseToJsonElement(it) as? JsonObject }.getOrNull() }
  ?.let { (it["exp"] as? JsonPrimitive)?.longOrNull }
  ?.takeIf { it > 0L }

@OptIn(ExperimentalEncodingApi::class)
private fun decodeBase64Payload(encoded: String): String? {
  val normalized = encoded.trim().replace('-', '+').replace('_', '/')
  val remainder = normalized.length % 4
  val padded = if (remainder == 0) normalized else normalized + "=".repeat(4 - remainder)
  return runCatching { Base64.decode(padded).decodeToString() }.getOrNull()
}
