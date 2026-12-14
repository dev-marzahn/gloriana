package dev.marzahn.gloriana.stubhost

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.httpMethod
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Base64

private const val STUB_EXPIRES_AT = 4_102_444_800L
private const val DEFAULT_PAGE_SIZE = 34
private const val FOLLOWING_PAGE_SIZE = 2
private const val FOLLOWING_TOTAL = 3
private const val POPULAR_TOTAL = 2
private const val PAGINATION_LIMIT = 10_000
private const val BEARER_PREFIX = "Bearer "

private const val JANITOR_CHECK_PAGE =
  "<!DOCTYPE html><html><head><title>Just a moment...</title></head><body>Checking your browser...</body></html>"

internal const val JANITOR_UNAUTHORIZED_BODY =
  """{"message":"Sign in to search and browse more characters.","statusCode":401}"""

internal const val JANITOR_NOT_FOUND_BODY = """{"message":"Not found","statusCode":404}"""

private val STUB_JWT: String = run {
  val encoder = Base64.getUrlEncoder().withoutPadding()
  val header = encoder.encodeToString("""{"alg":"none"}""".toByteArray())
  val payload = encoder.encodeToString("""{"sub":"$STUB_USER_ID","exp":$STUB_EXPIRES_AT}""".toByteArray())
  "$header.$payload.c2ln"
}

private val LOGIN_HTML: String =
  "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>" +
    "<title>Sign in</title></head><body style='font-family:sans-serif;padding:24px'>" +
    "<h2>Stub sign-in</h2>" +
    "<button style='font-size:20px;padding:12px' onclick=\"var s=btoa(JSON.stringify({access_token:'" +
    STUB_JWT + "',expires_at:" + STUB_EXPIRES_AT + "}));" +
    "document.cookie='sb-stub-auth-token=base64-'+s+'; path=/';" +
    "location.href='home'\">Sign in</button></body></html>"

private const val HOME_HTML = "<!doctype html><html><body>Signed in</body></html>"

internal enum class FollowingPages {
  Populated {
    override fun pageJson(page: Int): String = when (page) {
      1 -> JanitorFixtures.listFollowingPage1
      2 -> JanitorFixtures.listFollowingPage2
      else -> emptyPageJson(page, FOLLOWING_PAGE_SIZE, total = FOLLOWING_TOTAL)
    }
  },
  Empty {
    override fun pageJson(page: Int): String = when (page) {
      1 -> JanitorFixtures.listFollowingEmpty
      else -> emptyPageJson(page, DEFAULT_PAGE_SIZE, total = 0)
    }
  },
  ;

  abstract fun pageJson(page: Int): String
}

internal enum class JanitorStubMode(
  val segment: String,
  val followingPages: FollowingPages = FollowingPages.Populated,
) {
  Normal("normal"),
  FollowingEmpty("following-empty", FollowingPages.Empty),
  ServerError("500"),
  HtmlCheck("html-check"),
  Unauthorized("401"),
  ;

  companion object {
    val bySegment: Map<String, JanitorStubMode> = entries.associateBy(JanitorStubMode::segment)
  }
}

internal suspend fun ApplicationCall.respondJanitor(
  mode: JanitorStubMode,
  subpath: String,
  body: String,
  state: JanitorStubState,
) = when (mode) {
  JanitorStubMode.ServerError ->
    respondJson("""{"message":"Internal server error","statusCode":500}""", HttpStatusCode.InternalServerError)
  JanitorStubMode.HtmlCheck ->
    respondText(JANITOR_CHECK_PAGE, ContentType.Text.Html, HttpStatusCode.Forbidden)
  JanitorStubMode.Unauthorized ->
    respondJson(JANITOR_UNAUTHORIZED_BODY, HttpStatusCode.Unauthorized)
  JanitorStubMode.Normal,
  JanitorStubMode.FollowingEmpty,
  -> respondJanitorCatalog(subpath, body, state, mode.followingPages)
}

internal fun ApplicationCall.hasBearerAuth(): Boolean {
  val header = request.headers[HttpHeaders.Authorization] ?: return false
  return header.startsWith(BEARER_PREFIX, ignoreCase = true) &&
    header.substring(BEARER_PREFIX.length).isNotBlank()
}

private suspend fun ApplicationCall.respondJanitorCatalog(
  subpath: String,
  body: String,
  state: JanitorStubState,
  followingPages: FollowingPages,
) {
  val method = request.httpMethod
  val normalized = subpath.trimEnd('/').ifEmpty { "/" }
  when {
    normalized == "/hampter/chats" || normalized.startsWith("/hampter/chats/") ->
      respondChatRoute(method, normalized, body, state)
    method == HttpMethod.Post && normalized == "/generateAlpha" ->
      respondGenerateAlpha(body)
    method == HttpMethod.Get ->
      respondJanitorGet(normalized, followingPages)
    else -> respondJson(JANITOR_NOT_FOUND_BODY, HttpStatusCode.NotFound)
  }
}

private suspend fun ApplicationCall.respondJanitorGet(normalized: String, followingPages: FollowingPages) = when {
  normalized == "/login" -> respondText(LOGIN_HTML, ContentType.Text.Html, HttpStatusCode.OK)
  normalized == "/home" -> respondText(HOME_HTML, ContentType.Text.Html, HttpStatusCode.OK)
  normalized.startsWith("/bot-avatars/") ->
    respondBytes(JanitorFixtures.stubPngBytes, ContentType.Image.PNG, HttpStatusCode.OK)
  normalized == "/hampter/characters" -> respondCharactersList(followingPages)
  normalized.startsWith("/hampter/characters/") ->
    respondOrNotFound(JanitorFixtures.characterJson(normalized.removePrefix("/hampter/characters/")))
  normalized.startsWith("/hampter/script/") ->
    respondOrNotFound(JanitorFixtures.scriptJson(normalized.removePrefix("/hampter/script/")))
  else -> respondJson(JANITOR_NOT_FOUND_BODY, HttpStatusCode.NotFound)
}

private suspend fun ApplicationCall.respondOrNotFound(json: String?) = if (json != null) {
  respondJson(json, HttpStatusCode.OK)
} else {
  respondJson(JANITOR_NOT_FOUND_BODY, HttpStatusCode.NotFound)
}

private suspend fun ApplicationCall.respondCharactersList(followingPages: FollowingPages) {
  val page = request.queryParameters["page"]?.toIntOrNull() ?: 1
  val following = request.queryParameters["following"] == "true"
  val needsAuth = following || page > 1 || request.queryParameters["search"] != null
  if (needsAuth && !hasBearerAuth()) {
    respondJson(JANITOR_UNAUTHORIZED_BODY, HttpStatusCode.Unauthorized)
  } else {
    val payload = when {
      following -> followingPages.pageJson(page)
      page == 1 -> JanitorFixtures.listPopularPage1
      else -> emptyPageJson(page, DEFAULT_PAGE_SIZE, total = POPULAR_TOTAL)
    }
    respondJson(payload, HttpStatusCode.OK)
  }
}

private fun emptyPageJson(page: Int, size: Int, total: Int): String = buildJsonObject {
  put("data", JsonArray(emptyList()))
  put("page", page)
  put("size", size)
  put("total", total)
  put("filtered_total", total)
  put("pagination_limit", PAGINATION_LIMIT)
  put("total_relation", "eq")
}.toString()
