package dev.marzahn.gloriana.ui.rendering.links

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MessageLinkUrlTest {
  @Test
  fun splitsSchemeAndHostFromPathAndQuery() {
    val parsed = assertNotNull(
      MessageLinkUrl.parse("https://tickets.harbour-ferries.example/night/crossing?from=harbour-gate&seat=4"),
    )
    assertEquals("https://tickets.harbour-ferries.example/night/crossing?from=harbour-gate&seat=4", parsed.raw)
    assertEquals("https://", parsed.schemePrefix)
    assertEquals("", parsed.userInfo)
    assertEquals("tickets.harbour-ferries.example", parsed.host)
    assertEquals("/night/crossing?from=harbour-gate&seat=4", parsed.remainder)
  }

  @Test
  fun separatesUserInfoFromHostToExposePhishingUrls() {
    val parsed = assertNotNull(MessageLinkUrl.parse("https://bank.example@evil.example/x"))
    assertEquals("https://", parsed.schemePrefix)
    assertEquals("bank.example@", parsed.userInfo)
    assertEquals("evil.example", parsed.host)
    assertEquals("/x", parsed.remainder)
    assertEquals(parsed.raw, parsed.schemePrefix + parsed.userInfo + parsed.host + parsed.remainder)
  }

  @Test
  fun handlesPortsIpv6QueryFragmentAndBareOrigin() {
    val withPort = assertNotNull(MessageLinkUrl.parse("http://example.com:8080/a?b=c#d"))
    assertEquals("http://", withPort.schemePrefix)
    assertEquals("", withPort.userInfo)
    assertEquals("example.com:8080", withPort.host)
    assertEquals("/a?b=c#d", withPort.remainder)

    val bare = assertNotNull(MessageLinkUrl.parse("  HTTPS://Example.COM  "))
    assertEquals("HTTPS://Example.COM", bare.raw)
    assertEquals("HTTPS://", bare.schemePrefix)
    assertEquals("Example.COM", bare.host)
    assertEquals("", bare.remainder)

    val queryOnly = assertNotNull(MessageLinkUrl.parse("https://example.com?q=1"))
    assertEquals("example.com", queryOnly.host)
    assertEquals("?q=1", queryOnly.remainder)

    val fragmentOnly = assertNotNull(MessageLinkUrl.parse("https://example.com#section"))
    assertEquals("example.com", fragmentOnly.host)
    assertEquals("#section", fragmentOnly.remainder)

    val ipv6 = assertNotNull(MessageLinkUrl.parse("https://[::1]:8443/path"))
    assertEquals("[::1]:8443", ipv6.host)
    assertEquals("/path", ipv6.remainder)
  }

  @Test
  fun rejectsNonHttpSchemesAndMalformedAuthorities() {
    val rejected = listOf(
      null,
      "",
      "   ",
      "javascript:alert(1)",
      "file:///etc/passwd",
      "mailto:user@example.com",
      "tel:+1234567890",
      "data:text/html,<h1>hi</h1>",
      "intent://example.com/#Intent;scheme=https;end",
      "about:blank",
      "http://",
      "https:///path",
      "https://user@/path",
      "https://a.example\\@evil.example/path",
      "http://has space.example/path",
      "https:example.com/no-slashes",
      "http:foo",
    )
    rejected.forEach { candidate ->
      assertNull(MessageLinkUrl.parse(candidate), "Expected $candidate to be rejected")
    }
  }
}
