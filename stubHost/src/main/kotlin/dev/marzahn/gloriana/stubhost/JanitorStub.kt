package dev.marzahn.gloriana.stubhost

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respondText

private const val JANITOR_CHECK_PAGE =
  "<!DOCTYPE html><html><head><title>Just a moment...</title></head><body>Checking your browser...</body></html>"

private const val JANITOR_UNAUTHORIZED_BODY =
  """{"message":"Sign in to search and browse more characters.","statusCode":401}"""

internal enum class JanitorStubMode(val segment: String) {
  ServerError("500"),
  HtmlCheck("html-check"),
  Unauthorized("401"),
  ;

  companion object {
    val bySegment: Map<String, JanitorStubMode> = entries.associateBy(JanitorStubMode::segment)
  }
}

internal suspend fun ApplicationCall.respondJanitor(mode: JanitorStubMode) = when (mode) {
  JanitorStubMode.ServerError ->
    respondJson("""{"message":"Internal server error","statusCode":500}""", HttpStatusCode.InternalServerError)
  JanitorStubMode.HtmlCheck ->
    respondText(JANITOR_CHECK_PAGE, ContentType.Text.Html, HttpStatusCode.Forbidden)
  JanitorStubMode.Unauthorized ->
    respondJson(JANITOR_UNAUTHORIZED_BODY, HttpStatusCode.Unauthorized)
}
