package dev.marzahn.gloriana.logic.connection.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HostMessageTest {
  private val noSecrets = Scrubber(emptySet())

  private fun messageIn(body: String): String? = hostMessageOf(body, noSecrets::scrub)

  @Test
  fun aJsonBodyGivesTheFirstStringOfErrorMessageMessageDetailOrError() {
    val bodies = mapOf(
      """{"error":{"type":"invalid_request","message":"model not found"},"message":"outer"}""" to "model not found",
      """{"error":{"code":400},"message":"top message","detail":"later"}""" to "top message",
      """{"detail":"Not allowed","error":"later"}""" to "Not allowed",
      """{"detail":[{"msg":"field required"}],"error":"Bad input"}""" to "Bad input",
      """{"error":"quota exceeded"}""" to "quota exceeded",
    )

    bodies.forEach { (body, said) -> assertEquals(said, messageIn(body), body) }
  }

  @Test
  fun aJsonBodyWithoutThoseStringsSaysNothing() {
    listOf("""{"error":{"code":500}}""", """{"message":""}""", """[{"message":"in a list"}]""", "{}").forEach {
      assertNull(messageIn(it), it)
    }
  }

  @Test
  fun aShortPlainTextBodyIsSaidWithItsWhiteSpaceFolded() {
    val body = listOf("  Upstream model", "\tis overloaded,   try later", "").joinToString("\n")
    assertEquals("Upstream model is overloaded, try later", messageIn(body))
  }

  @Test
  fun aPlainTextBodyOverThreeHundredCharactersSaysNothing() {
    val atLimit = "a".repeat(PLAIN_HOST_MESSAGE_MAX_CHARACTERS)

    assertEquals(atLimit, messageIn(atLimit))
    assertNull(messageIn(atLimit + "a"))
  }

  @Test
  fun anHtmlPageSaysNothing() {
    assertNull(messageIn("<!DOCTYPE html><html><body><h1>502 Bad Gateway</h1></body></html>"))
    assertNull(messageIn("<html><body>Error</body></html>"))
  }

  @Test
  fun aBlankBodySaysNothing() {
    assertNull(messageIn(" \n "))
  }

  @Test
  fun everyFailureWithABodySaysTheHostsMessage() {
    val said = noSecrets.errorBody("""{"error":{"message":"no such model"}}""")

    assertEquals("no such model", ModelApiError.HostError(404, said).hostMessage)
    assertEquals("no such model", ModelApiError.KeyRejected(401, said).hostMessage)
    assertEquals("no such model", ModelApiError.RateLimited(said, null).hostMessage)
  }
}
