package dev.marzahn.gloriana.logic.connection.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HostMessageTest {
  @Test
  fun aJsonBodyGivesTheFirstStringOfErrorMessageMessageDetailOrError() {
    val bodies = mapOf(
      """{"error":{"type":"invalid_request","message":"model not found"},"message":"outer"}""" to "model not found",
      """{"error":{"code":400},"message":"top message","detail":"later"}""" to "top message",
      """{"detail":"Not allowed","error":"later"}""" to "Not allowed",
      """{"detail":[{"msg":"field required"}],"error":"Bad input"}""" to "Bad input",
      """{"error":"quota exceeded"}""" to "quota exceeded",
    )

    bodies.forEach { (body, said) -> assertEquals(said, hostMessageOf(body), body) }
  }

  @Test
  fun aJsonBodyWithoutThoseStringsSaysNothing() {
    listOf("""{"error":{"code":500}}""", """{"message":""}""", """[{"message":"in a list"}]""", "{}").forEach {
      assertNull(hostMessageOf(it), it)
    }
  }

  @Test
  fun aShortPlainTextBodyIsSaidWithItsWhiteSpaceFolded() {
    val body = "  Upstream model\n\tis overloaded,   try later\n"
    assertEquals("Upstream model is overloaded, try later", hostMessageOf(body))
  }

  @Test
  fun aPlainTextBodyOverThreeHundredCharactersSaysNothing() {
    val atLimit = "a".repeat(PLAIN_HOST_MESSAGE_MAX_CHARACTERS)

    assertEquals(atLimit, hostMessageOf(atLimit))
    assertNull(hostMessageOf(atLimit + "a"))
  }

  @Test
  fun anHtmlPageSaysNothing() {
    assertNull(hostMessageOf("<!DOCTYPE html><html><body><h1>502 Bad Gateway</h1></body></html>"))
    assertNull(hostMessageOf("<html><body>Error</body></html>"))
  }

  @Test
  fun aBlankBodySaysNothing() {
    assertNull(hostMessageOf(" \n "))
  }

  @Test
  fun everyFailureWithABodySaysTheHostsMessage() {
    val body = """{"error":{"message":"no such model"}}"""

    assertEquals("no such model", ModelApiError.HostError(404, body).hostMessage())
    assertEquals("no such model", ModelApiError.KeyRejected(401, body).hostMessage())
    assertEquals("no such model", ModelApiError.RateLimited(body, null).hostMessage())
  }
}
