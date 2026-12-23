package dev.marzahn.gloriana.stubhost

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class ModelListTest {
  @TempDir
  lateinit var folder: Path

  private suspend fun ApplicationTestBuilder.list(
    mode: String,
    anthropic: Boolean,
    headers: Map<String, String> = emptyMap(),
  ): HttpResponse = client.get("/$mode/v1/models") {
    if (anthropic) header("anthropic-version", "2023-06-01")
    headers.forEach { (name, value) -> header(name, value) }
  }

  @Test
  fun `an Anthropic request gets a model page with display names`() = stubHostTest(folder) {
    val response = list("normal", anthropic = true)

    assertEquals(HttpStatusCode.OK, response.status)
    val page = parseObject(response.bodyAsText())
    val models = page.objects("data")
    assertEquals(stubModelIds, models.map { model -> model.text("id") })
    assertEquals(listOf("Stub Model Large", "Stub Model Small"), models.map { model -> model.text("display_name") })
    assertEquals(listOf("model"), models.map { model -> model.text("type") }.distinct())
    assertEquals("false", page.textOrNull("has_more"))
  }

  @Test
  fun `a request without anthropic-version gets the OpenAI model list`() = stubHostTest(folder) {
    val list = parseObject(list("normal", anthropic = false).bodyAsText())

    assertEquals("list", list.text("object"))
    assertEquals(stubModelIds, list.objects("data").map { model -> model.text("id") })
    assertEquals(listOf("model"), list.objects("data").map { model -> model.text("object") }.distinct())
  }

  @Test
  fun `empty-list lists nothing and no-list answers 404 in the format's shape`() = stubHostTest(folder) {
    listOf(true, false).forEach { anthropic ->
      assertEquals(emptyList(), parseObject(list("empty-list", anthropic).bodyAsText()).objects("data"))
      val missing = list("no-list", anthropic)
      assertEquals(HttpStatusCode.NotFound, missing.status)
      val error = parseObject(missing.bodyAsText()).obj("error")
      assertEquals(if (anthropic) "not_found_error" else "invalid_request_error", error.text("type"))
    }
  }

  @Test
  fun `a failing mode fails the list with its status and the key echoed where asked`() = stubHostTest(folder) {
    mapOf("401" to 401, "429" to 429, "500" to 500, "stream-error" to 500).forEach { (mode, status) ->
      assertEquals(status, list(mode, anthropic = false).status.value, mode)
    }
    val echoed = list("key-echo", anthropic = true, headers = mapOf("x-api-key" to "MARKER-LIST-1"))
    assertEquals(HttpStatusCode.Unauthorized, echoed.status)
    assertEquals("The key MARKER-LIST-1 is not valid.", AnthropicReader.errorMessage(parseObject(echoed.bodyAsText())))
    val bearer =
      list("key-echo", anthropic = false, headers = mapOf(HttpHeaders.Authorization to "Bearer MARKER-LIST-2"))
    assertEquals("The key MARKER-LIST-2 is not valid.", parseObject(bearer.bodyAsText()).obj("error").text("message"))
  }

  @Test
  fun `a custom anthropic-version beside an OpenAI key is echoed in the OpenAI shape`() = stubHostTest(folder) {
    val sent = mapOf(HttpHeaders.Authorization to "Bearer MARKER-LIST-3", "anthropic-version" to "MARKER-VERSION")

    val error = parseObject(list("key-echo", anthropic = false, headers = sent).bodyAsText()).obj("error")

    assertEquals("invalid_api_key", error.text("code"))
    assertEquals("The key MARKER-LIST-3 is not valid. Custom headers: MARKER-VERSION", error.text("message"))
  }

  @Test
  fun `the list request is recorded with its query`() = stubHostTest(folder) { record ->
    client.get("/normal/v1/models?limit=1000")

    val line = parseObject(record.read().lines().first(String::isNotBlank))
    assertEquals("GET", line.text("method"))
    assertEquals("/normal/v1/models", line.text("path"))
    assertEquals("limit=1000", line.text("query"))
  }
}
