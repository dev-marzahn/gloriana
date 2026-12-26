package dev.marzahn.gloriana.logic.janitor

import dev.marzahn.gloriana.logic.debug.DebugSwitches
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.parseUrl

internal const val JANITOR_API_ORIGIN = "https://janitorai.com"
internal const val JANITOR_AVATAR_ORIGIN = "https://ella.janitorai.com"
internal const val BROWSE_AVATAR_WIDTH = 400

private val PRODUCTION_API_URL = Url(JANITOR_API_ORIGIN)
private val PRODUCTION_AVATAR_URL = Url(JANITOR_AVATAR_ORIGIN)
private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost", "::1", "[::1]", "10.0.2.2")

internal sealed interface ResolvedBaseUrl {
  data class Allowed(val url: Url) : ResolvedBaseUrl

  data object Refused : ResolvedBaseUrl
}

internal class AllowedOrigins(
  val api: ResolvedBaseUrl,
  val avatar: ResolvedBaseUrl,
) {
  fun isApiHost(url: Url): Boolean =
    matchesOrigin(url, PRODUCTION_API_URL) || (api is ResolvedBaseUrl.Allowed && matchesOrigin(url, api.url))

  fun isAllowedHost(url: Url): Boolean =
    isApiHost(url) ||
      matchesOrigin(url, PRODUCTION_AVATAR_URL) ||
      (avatar is ResolvedBaseUrl.Allowed && matchesOrigin(url, avatar.url))
}

internal class JanitorHosts(private val switches: DebugSwitches) {
  fun resolveOrigins(): AllowedOrigins = AllowedOrigins(
    api = resolve(JanitorDebugSetting.ApiBaseUrl, PRODUCTION_API_URL),
    avatar = resolve(JanitorDebugSetting.AvatarBaseUrl, PRODUCTION_AVATAR_URL),
  )

  fun apiBaseUrl(): ResolvedBaseUrl = resolve(JanitorDebugSetting.ApiBaseUrl, PRODUCTION_API_URL)

  fun isAllowedHost(url: Url): Boolean = resolveOrigins().isAllowedHost(url)

  fun isApiHost(url: Url): Boolean = resolveOrigins().isApiHost(url)

  fun buildAvatarUrl(avatarFileName: String?, width: Int? = null): String? {
    val fileName = sanitizeAvatarFileName(avatarFileName)
    val base = (resolve(JanitorDebugSetting.AvatarBaseUrl, PRODUCTION_AVATAR_URL) as? ResolvedBaseUrl.Allowed)?.url
    return if (fileName == null || base == null) {
      null
    } else {
      val prefix = base.toString().trimEnd('/')
      val query = width?.let { "?width=$it" }.orEmpty()
      "$prefix/bot-avatars/$fileName$query"
    }
  }

  private fun resolve(setting: JanitorDebugSetting, defaultOrigin: Url): ResolvedBaseUrl {
    val override = switches.string(setting) ?: return ResolvedBaseUrl.Allowed(defaultOrigin)
    return parseLoopbackOverride(override)?.let(ResolvedBaseUrl::Allowed) ?: ResolvedBaseUrl.Refused
  }
}

object JanitorHostPolicy {
  fun isAllowedLoginUrl(loginUrl: String, apiBaseUrl: String): Boolean {
    val login = parseHttpUrl(loginUrl)
    val api = parseHttpUrl(apiBaseUrl)
    val allowedApi = api != null &&
      (matchesOrigin(api, PRODUCTION_API_URL) || parseLoopbackOverride(apiBaseUrl) != null)
    return login != null && allowedApi && matchesOrigin(login, api) && isLoginPath(login.encodedPath)
  }
}

internal fun sanitizeAvatarFileName(raw: String?): String? {
  val trimmed = raw?.trim()?.takeIf(String::isNotEmpty) ?: return null
  val unsafe = trimmed.contains('/') ||
    trimmed.contains('\\') ||
    trimmed.contains('?') ||
    trimmed.contains('#') ||
    trimmed.contains(':') ||
    trimmed.contains("..") ||
    trimmed == "."
  return trimmed.takeUnless { unsafe }
}

private fun matchesOrigin(url: Url, origin: Url): Boolean =
  url.protocol == origin.protocol &&
    url.host.equals(origin.host, ignoreCase = true) &&
    url.port == origin.port

private fun parseLoopbackOverride(raw: String): Url? {
  val parsed = parseHttpUrl(raw.trimEnd('/')) ?: return null
  val allowedProtocol = parsed.protocol == URLProtocol.HTTP || parsed.protocol == URLProtocol.HTTPS
  val allowedHost = parsed.host.lowercase() in LOOPBACK_HOSTS
  return parsed.takeIf { allowedProtocol && allowedHost }
}

private fun parseHttpUrl(raw: String): Url? {
  val trimmed = raw.trim()
  val hasHttpScheme = trimmed.startsWith("http://", ignoreCase = true) ||
    trimmed.startsWith("https://", ignoreCase = true)
  if (!hasHttpScheme || trimmed.any(Char::isWhitespace)) return null
  return parseUrl(trimmed)?.takeIf { it.host.isNotBlank() }
}

private fun isLoginPath(encodedPath: String): Boolean {
  val normalized = encodedPath.trimEnd('/').lowercase()
  return normalized == "/login" || normalized.startsWith("/login/")
}
