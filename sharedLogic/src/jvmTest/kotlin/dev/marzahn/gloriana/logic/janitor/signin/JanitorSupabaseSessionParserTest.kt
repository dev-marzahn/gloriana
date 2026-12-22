package dev.marzahn.gloriana.logic.janitor.signin

import dev.marzahn.gloriana.logic.janitor.JanitorSession
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JanitorSupabaseSessionParserTest {
  @Test
  fun parsesSingleJsonCookieAndDropsRefreshToken() {
    val cookie = """sb-xyz-auth-token={"access_token":"tok-123","expires_at":1893456000,"refresh_token":"ref-secret"}"""
    assertEquals(
      JanitorSession("tok-123", 1_893_456_000L),
      JanitorSupabaseSessionParser.parseFromCookieHeader(cookie),
    )
  }

  @Test
  fun parsesChunkedCookiesInNumericOrder() {
    val full = """{"access_token":"tok-chunked-jwt","expires_at":1893456789,"refresh_token":"ref-ignored"}"""
    val part0 = full.substring(0, 20)
    val part1 = full.substring(20, 45)
    val part2 = full.substring(45)
    val cookies = linkedMapOf(
      "other" to "value",
      "sb-abc-auth-token.2" to part2,
      "sb-abc-auth-token.0" to part0,
      "sb-abc-auth-token.1" to part1,
    )
    assertEquals(
      JanitorSession("tok-chunked-jwt", 1_893_456_789L),
      JanitorSupabaseSessionParser.parseFromCookies(cookies),
    )
  }

  @OptIn(ExperimentalEncodingApi::class)
  @Test
  fun parsesBase64PrefixedSsrCookie() {
    val json = """{"access_token":"tok-ssr","expires_at":1900000000,"refresh_token":"no-keep"}"""
    val encoded = "base64-" + Base64.UrlSafe.encode(json.encodeToByteArray()).trimEnd('=')
    val header = "foo=bar; sb-proj-auth-token=$encoded; baz=qux"
    assertEquals(
      JanitorSession("tok-ssr", 1_900_000_000L),
      JanitorSupabaseSessionParser.parseFromCookieHeader(header),
    )
  }

  @OptIn(ExperimentalEncodingApi::class)
  @Test
  fun parsesArrayCookieUsingJwtExpFallback() {
    val jwtHeader = Base64.UrlSafe.encode("""{"alg":"HS256","typ":"JWT"}""".encodeToByteArray()).trimEnd('=')
    val jwtPayload = Base64.UrlSafe.encode("""{"sub":"u1","exp":1911111111}""".encodeToByteArray()).trimEnd('=')
    val jwt = "$jwtHeader.$jwtPayload.sig"
    val header = """sb-proj-auth-token=["$jwt","refresh-ignored"]"""
    assertEquals(
      JanitorSession(jwt, 1_911_111_111L),
      JanitorSupabaseSessionParser.parseFromCookieHeader(header),
    )
  }

  @Test
  fun parsesScriptResultJsonStringAndRejectsNull() {
    val raw = "\"{\\\"access_token\\\":\\\"tok-script\\\",\\\"expires_at\\\":1922222222}\""
    assertEquals(
      JanitorSession("tok-script", 1_922_222_222L),
      JanitorSupabaseSessionParser.parseFromScriptResult(raw),
    )
    assertNull(JanitorSupabaseSessionParser.parseFromScriptResult("null"))
    assertNull(JanitorSupabaseSessionParser.parseFromScriptResult("undefined"))
    assertNull(JanitorSupabaseSessionParser.parseFromScriptResult(""))
  }

  @Test
  fun malformedSessionDataIsNoSession() {
    val base = "https://janitorai.com"
    listOf("""{"access_token":""", "base64-%%%", "base64-a*b", "%zz", "a.!.c", """["a.!.c"]""").forEach { malformed ->
      assertNull(JanitorSupabaseSessionParser.parseFromScriptResult(malformed), malformed)
      assertNull(JanitorSupabaseSessionParser.parseFromCookies(mapOf("sb-x-auth-token" to malformed)), malformed)
      assertNull(
        JanitorSupabaseSessionParser.parseFromUrlFragment("$base/login#access_token=$malformed", base),
        malformed,
      )
    }
    assertNull(JanitorSupabaseSessionParser.parseFromUrlFragment("https://[::1#access_token=a", base))
    assertFalse(JanitorSupabaseSessionParser.isSettledSignedInUrl("https://janitorai.com:port/", base))
  }

  @Test
  fun aBrokenPercentEscapeKeepsTheRestOfTheSessionReadable() {
    assertEquals(
      JanitorSession("tok%zz", 1_922_222_222L),
      JanitorSupabaseSessionParser.parseFromCookies(
        mapOf("sb-x-auth-token" to """{"access_token":"tok%zz","expires_at":1922222222}"""),
      ),
    )
  }

  @Test
  fun detectsSettledSignedInUrlsOnlyOnAllowedOriginOffLoginPaths() {
    val base = "https://janitorai.com"
    assertTrue(JanitorSupabaseSessionParser.isSettledSignedInUrl("https://janitorai.com/", base))
    assertTrue(JanitorSupabaseSessionParser.isSettledSignedInUrl("https://janitorai.com/characters", base))
    assertFalse(JanitorSupabaseSessionParser.isSettledSignedInUrl("https://janitorai.com/login", base))
    assertFalse(JanitorSupabaseSessionParser.isSettledSignedInUrl("https://janitorai.com/login?next=/", base))
    assertFalse(JanitorSupabaseSessionParser.isSettledSignedInUrl("https://janitorai.com/auth/callback", base))
    assertFalse(JanitorSupabaseSessionParser.isSettledSignedInUrl("https://janitorai.com/register", base))
    assertFalse(JanitorSupabaseSessionParser.isSettledSignedInUrl("https://accounts.google.com/", base))
    assertFalse(JanitorSupabaseSessionParser.isSettledSignedInUrl("https://evil.example/characters", base))
  }

  @OptIn(ExperimentalEncodingApi::class)
  @Test
  fun parsesUrlFragmentOnAllowedOriginAndRejectsOtherOrigins() {
    val base = "https://janitorai.com"
    val fragmentUrl =
      "https://janitorai.com/login#access_token=frag-jwt&expires_at=1933333333&refresh_token=ref&token_type=bearer"
    assertEquals(
      JanitorSession("frag-jwt", 1_933_333_333L),
      JanitorSupabaseSessionParser.parseFromUrlFragment(fragmentUrl, base),
    )

    val jwtHeader = Base64.UrlSafe.encode("""{"alg":"HS256","typ":"JWT"}""".encodeToByteArray()).trimEnd('=')
    val jwtPayload = Base64.UrlSafe.encode("""{"sub":"u1","exp":1944444444}""".encodeToByteArray()).trimEnd('=')
    val jwt = "$jwtHeader.$jwtPayload.sig"
    assertEquals(
      JanitorSession(jwt, 1_944_444_444L),
      JanitorSupabaseSessionParser.parseFromUrlFragment("https://janitorai.com/login#access_token=$jwt", base),
    )

    assertNull(
      JanitorSupabaseSessionParser.parseFromUrlFragment(
        "https://evil.example/login#access_token=frag-jwt&expires_at=1933333333",
        base,
      ),
    )
    assertNull(JanitorSupabaseSessionParser.parseFromUrlFragment("https://janitorai.com/login", base))
  }

  @Test
  fun allowsOnlyWebNavigationSchemes() {
    assertTrue(JanitorSupabaseSessionParser.isAllowedNavigationScheme("https://janitorai.com/login"))
    assertTrue(JanitorSupabaseSessionParser.isAllowedNavigationScheme("http://127.0.0.1:8080/login"))
    assertTrue(JanitorSupabaseSessionParser.isAllowedNavigationScheme("about:blank"))
    assertFalse(JanitorSupabaseSessionParser.isAllowedNavigationScheme("intent://janitorai.com/login#Intent;end"))
    assertFalse(JanitorSupabaseSessionParser.isAllowedNavigationScheme("janitorai://callback"))
    assertFalse(JanitorSupabaseSessionParser.isAllowedNavigationScheme("market://details?id=com.example"))
    assertFalse(JanitorSupabaseSessionParser.isAllowedNavigationScheme("file:///etc/passwd"))
  }

  @Test
  fun allowedNavigationTargetRejectsBlankAboutBlankAndDisallowedSchemes() {
    assertEquals(
      "https://janitorai.com/login",
      JanitorSupabaseSessionParser.allowedNavigationTargetOrNull("  https://janitorai.com/login  "),
    )
    assertEquals(
      "http://127.0.0.1:8080/login",
      JanitorSupabaseSessionParser.allowedNavigationTargetOrNull("http://127.0.0.1:8080/login"),
    )
    assertNull(JanitorSupabaseSessionParser.allowedNavigationTargetOrNull(null))
    assertNull(JanitorSupabaseSessionParser.allowedNavigationTargetOrNull(""))
    assertNull(JanitorSupabaseSessionParser.allowedNavigationTargetOrNull("   "))
    assertNull(JanitorSupabaseSessionParser.allowedNavigationTargetOrNull("about:blank"))
    assertNull(JanitorSupabaseSessionParser.allowedNavigationTargetOrNull("ABOUT:BLANK"))
    assertNull(JanitorSupabaseSessionParser.allowedNavigationTargetOrNull("intent://janitorai.com/login#Intent;end"))
    assertNull(JanitorSupabaseSessionParser.allowedNavigationTargetOrNull("file:///etc/passwd"))
  }

  @Test
  fun rejectsGuessedSessionShapesAndOnlyTargetsSupabaseLocalStorageKeys() {
    assertNull(
      JanitorSupabaseSessionParser.parseFromScriptResult(
        """{"session":{"access_token":"guessed-jwt","expires_at":1922222222}}""",
      ),
    )
    assertNull(
      JanitorSupabaseSessionParser.parseFromScriptResult(
        """{"state":{"session":{"access_token":"guessed-jwt","expires_at":1922222222}}}""",
      ),
    )
    assertEquals(
      JanitorSession("v1-jwt", 1_922_222_222L),
      JanitorSupabaseSessionParser.parseFromScriptResult(
        """{"currentSession":{"access_token":"v1-jwt","expires_at":1922222222}}""",
      ),
    )
    val script = JanitorSupabaseSessionParser.SessionReadScript
    assertFalse(script.contains(".state.session"))
    assertFalse(script.contains(".session"))
    assertFalse(script.contains("fallback"))
    assertTrue(script.contains("catch (parseErr)"))
  }
}
