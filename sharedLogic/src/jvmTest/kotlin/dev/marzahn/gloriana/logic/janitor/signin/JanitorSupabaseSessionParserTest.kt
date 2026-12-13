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
}
