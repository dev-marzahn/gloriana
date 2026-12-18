package dev.marzahn.gloriana.stubhost

import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class EndpointsTest {
  private val endpoints = Endpoints(testModes)

  @Test
  fun `a path with its mode swapped keeps its labels and format`() {
    val target = assertIs<Target.Model>(endpoints.resolve(HttpMethod.Post, "/redirect/redirect/v1/responses"))

    assertEquals("/redirect/normal/v1/responses", target.path.withMode("normal"))
  }

  @Test
  fun `a format's path with no mode, an unknown mode or another method has no model`() {
    listOf(
      HttpMethod.Post to "/v1/messages",
      HttpMethod.Post to "normal/v1/messages",
      HttpMethod.Post to "/fast/v1/messages",
      HttpMethod.Get to "/normal/v1/messages",
    ).forEach { (method, path) ->
      assertEquals(Target.NoModel(AnthropicMessages), endpoints.resolve(method, path), "$method $path")
    }
  }

  @Test
  fun `a path that names no format is nowhere`() {
    listOf("/normal/v2/messages", "/normal/v1/completions", "/normal/v1", "/", "/record").forEach {
      assertEquals(Target.Nowhere, endpoints.resolve(HttpMethod.Post, it), it)
    }
  }
}
