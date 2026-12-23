package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.MASK
import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals

class ScrubberTest {
  private fun scrubberOf(connection: OpenedConnection) =
    checkNotNull(hostRequest(connection, HttpMethod.Post, "chat/completions", body = null)).scrubber

  @Test
  fun everyExactOccurrenceOfTheKeyInABodyIsMasked() {
    val scrubber = scrubberOf(openedConnection(ApiFormat.AnthropicMessages, key = "sk-1"))

    val echoed = scrubber.scrub("""{"error":"key sk-1 and sk-1 rejected"}""")

    assertEquals("""{"error":"key ••• and ••• rejected"}""", echoed)
  }

  @Test
  fun theKeyIsAlsoMaskedJsonEscapedAndPercentEncoded() {
    val scrubber = Scrubber(setOf("sk/a+b\"c"))

    assertEquals("$MASK $MASK $MASK", scrubber.scrub("""sk\/a+b\"c sk%2Fa%2Bb%22c sk/a+b"c"""))
  }

  @Test
  fun thePartAfterAnAuthSchemeIsMaskedOnItsOwnToo() {
    listOf(
      header("Authorization", "Bearer proxytok") to "invalid token $MASK",
      header("Authorization", "Digest proxytok") to "invalid token $MASK",
      header("X-Proxy-Auth", "Bearer proxytok") to "invalid token $MASK",
      header("X-Proxy-Auth", "bASIC proxytok") to "invalid token $MASK",
      header("X-Proxy-Auth", "token  proxytok") to "invalid token $MASK",
      header("X-Proxy-Auth", "Digest proxytok") to "invalid token proxytok",
      header("api-key", "Digest proxytok") to "invalid token proxytok",
    ).forEach { (sent, shown) ->
      val scrubber =
        scrubberOf(openedConnection(ApiFormat.OpenAiChatCompletions, key = null, headers = listOf(sent)))

      assertEquals(shown, scrubber.scrub("invalid token proxytok"), sent.value)
      assertEquals("sent $MASK", scrubber.scrub("sent ${sent.value}"), sent.value)
    }
  }

  @Test
  fun aShortKeyOrCredentialIsMaskedOnlyWhereItStandsAlone() {
    ApiFormat.entries.forEach { format ->
      val keyed = scrubberOf(openedConnection(format, key = "1"))
      assertEquals("401: key $MASK", keyed.scrub("401: key 1"), "$format")
    }
    listOf(header("api-key", "az"), header("Authorization", "Bearer az")).forEach { sent ->
      val custom = scrubberOf(openedConnection(ApiFormat.AnthropicMessages, key = null, headers = listOf(sent)))
      assertEquals("$MASK blaze", custom.scrub("az blaze"), sent.value)
    }
  }

  @Test
  fun aHeaderTheFormatAlwaysSendsIsNoSecretUntilACustomOneReplacesIt() {
    val body = "version 2023-06-01, version 2024-01-01"
    val replacing = listOf(header("anthropic-version", "2024-01-01"))

    val own = scrubberOf(openedConnection(ApiFormat.AnthropicMessages))
    val replaced = scrubberOf(openedConnection(ApiFormat.AnthropicMessages, headers = replacing))

    assertEquals(body, own.scrub(body))
    assertEquals("version 2023-06-01, version $MASK", replaced.scrub(body))
  }

  private fun shownWith(headerValue: String, body: String): HostErrorBody =
    scrubberOf(openedConnection(ApiFormat.OpenAiChatCompletions, headers = listOf(header("X-Tenant", headerValue))))
      .errorBody(body)

  @Test
  fun aShortCustomHeaderValueIsMaskedWhereItStandsAloneAndALongOneEverywhere() {
    listOf(
      Triple("1", "401: mode 1", "401: mode $MASK"),
      Triple("1", "mode=1", "mode=$MASK"),
      Triple("1", "1", MASK),
      Triple("off", "office is off", "office is $MASK"),
      Triple("off", "Off", "Off"),
      Triple("seven77", "xseven77 seven77", "xseven77 $MASK"),
      Triple("proxytok", "xproxytoky", "x${MASK}y"),
      Triple("Tenant  One", "for Tenant  One only", "for $MASK only"),
    ).forEach { (value, body, shown) ->
      val error = shownWith(value, body)
      assertEquals(shown, error.text, "$value in $body")
      assertEquals(shown, error.message, "$value in $body")
    }
  }

  @Test
  fun anEscapeCountsAsTheCharacterItStandsForInAValueAndBesideIt() {
    listOf(
      Triple("1", """mode\n1""", """mode\n$MASK"""),
      Triple("1", "mode%201", "mode%20$MASK"),
      Triple("1", """mode \u0031""", "mode $MASK"),
      Triple("1", """1\u0030""", """1\u0030"""),
      Triple("1", """\u00e91 %C3%A91 1%30""", """\u00e91 %C3%A91 1%30"""),
      Triple("1", """%E2%80%A61""", """%E2%80%A6$MASK"""),
      Triple("a b", "is%20a%20b", "is%20$MASK"),
      Triple("org%20one", "org%20one org%2520one", "$MASK $MASK"),
      Triple("""a\b%20cde""", """a\\b%20cde""", MASK),
      Triple("deadbeef12", "100%deadbeef12", "100%$MASK"),
    ).forEach { (value, body, shown) ->
      assertEquals(shown, shownWith(value, body).text, "$value in $body")
    }
  }

  @Test
  fun aMaskedNumberOrFieldNameLeavesTheHostsMessageReadable() {
    listOf(
      Triple("1", """{"error":{"code":1,"message":"mode 1 is off"}}""", "mode $MASK is off"),
      Triple("1", """{"error":{"message":"mode\n1"}}""", "mode $MASK"),
      Triple("message", """{"error":{"message":"no message sent"}}""", "no $MASK sent"),
      Triple("Tenant  One", """{"message":"for Tenant  One only"}""", "for $MASK only"),
    ).forEach { (value, body, message) -> assertEquals(message, shownWith(value, body).message, "$value in $body") }
  }

  @Test
  fun aConnectionWithNoKeyLeavesABodyAsItIs() {
    val scrubber = scrubberOf(openedConnection(ApiFormat.AnthropicMessages, key = null))

    assertEquals("body", scrubber.scrub("body"))
  }
}
