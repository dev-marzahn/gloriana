package dev.marzahn.gloriana.stubhost

import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val TEST_BEARER = "Bearer synthetic-test-token"

class JanitorStubTest {
  @TempDir
  lateinit var folder: Path

  @Test
  fun `following route requires auth and serves two recorded pages then empty`() = stubHostTest(folder) {
    val unauthed = client.get("/janitor/normal/hampter/characters?page=1&mode=all&sort=latest&following=true")
    assertEquals(HttpStatusCode.Unauthorized, unauthed.status)

    val page1 = client.get("/janitor/normal/hampter/characters?page=1&mode=all&sort=latest&following=true") {
      header(HttpHeaders.Authorization, TEST_BEARER)
    }
    assertEquals(HttpStatusCode.OK, page1.status)
    val page1Items = parseObject(page1.bodyAsText())["data"]!!.jsonArray
    assertEquals(2, page1Items.size)
    assertEquals("followed-char-1", page1Items[0].jsonObject["id"]?.jsonPrimitive?.content)

    val page2 = client.get("/janitor/normal/hampter/characters?page=2&mode=all&sort=latest&following=true") {
      header(HttpHeaders.Authorization, TEST_BEARER)
    }
    assertEquals(HttpStatusCode.OK, page2.status)
    val page2Items = parseObject(page2.bodyAsText())["data"]!!.jsonArray
    assertEquals(1, page2Items.size)
    assertEquals(FOLLOWED_HIDDEN_CHARACTER_ID, page2Items[0].jsonObject["id"]?.jsonPrimitive?.content)

    val page3 = client.get("/janitor/normal/hampter/characters?page=3&mode=all&sort=latest&following=true") {
      header(HttpHeaders.Authorization, TEST_BEARER)
    }
    assertEquals(HttpStatusCode.OK, page3.status)
    assertTrue(parseObject(page3.bodyAsText())["data"]!!.jsonArray.isEmpty())

    val publicDetail = client.get("/janitor/normal/hampter/characters/followed-char-1") {
      header(HttpHeaders.Authorization, TEST_BEARER)
    }
    assertEquals(HttpStatusCode.OK, publicDetail.status)
    val publicCard = parseObject(publicDetail.bodyAsText())
    assertEquals(
      "Stub public personality for Followed Character One.",
      publicCard["personality"]?.jsonPrimitive?.content,
    )
    assertEquals(
      "Stub public scenario for Followed Character One.",
      publicCard["scenario"]?.jsonPrimitive?.content,
    )
    assertEquals(
      "Stub public example dialog for Followed Character One.",
      publicCard["example_dialogs"]?.jsonPrimitive?.content,
    )
    assertEquals(
      "Stub public greeting for Followed Character One.",
      publicCard["first_message"]?.jsonPrimitive?.content,
    )
  }

  @Test
  fun `following-empty mode serves empty following list while public lists stay populated`() = stubHostTest(folder) {
    val empty = client.get("/janitor/following-empty/hampter/characters?page=1&mode=all&sort=latest&following=true") {
      header(HttpHeaders.Authorization, TEST_BEARER)
    }
    assertEquals(HttpStatusCode.OK, empty.status)
    val emptyJson = parseObject(empty.bodyAsText())
    assertTrue(emptyJson["data"]!!.jsonArray.isEmpty())
    assertEquals("0", emptyJson["filtered_total"]?.jsonPrimitive?.content)

    val popular = client.get("/janitor/following-empty/hampter/characters?page=1&mode=all&sort=popular")
    assertEquals(HttpStatusCode.OK, popular.status)
    assertEquals(2, parseObject(popular.bodyAsText())["data"]!!.jsonArray.size)
  }

  @Test
  fun `hidden definition probe lifecycle creates probes generates and records delete`() =
    stubHostTest(folder) { record ->
      val detail = client.get("/janitor/normal/hampter/characters/$FOLLOWED_HIDDEN_CHARACTER_ID") {
        header(HttpHeaders.Authorization, TEST_BEARER)
      }
      assertEquals(HttpStatusCode.OK, detail.status)
      assertEquals("false", parseObject(detail.bodyAsText())["showdefinition"]?.jsonPrimitive?.content)

      val create = client.post("/janitor/normal/hampter/chats") {
        header(HttpHeaders.Authorization, TEST_BEARER)
        contentType(ContentType.Application.Json)
        setBody("""{"character_id":"$FOLLOWED_HIDDEN_CHARACTER_ID"}""")
      }
      assertEquals(HttpStatusCode.OK, create.status)
      val chatId = parseObject(create.bodyAsText())["id"]!!.jsonPrimitive.content

      val msg = client.post("/janitor/normal/hampter/chats/$chatId/messages") {
        header(HttpHeaders.Authorization, TEST_BEARER)
        contentType(ContentType.Application.Json)
        setBody("""{"chat_id":"$chatId","character_id":"$FOLLOWED_HIDDEN_CHARACTER_ID","message":"nonce-123"}""")
      }
      assertEquals(HttpStatusCode.OK, msg.status)

      val fetched = client.get("/janitor/normal/hampter/chats/$chatId") {
        header(HttpHeaders.Authorization, TEST_BEARER)
      }
      assertEquals(HttpStatusCode.OK, fetched.status)
      val chatPayload = parseObject(fetched.bodyAsText())
      assertEquals(chatId, chatPayload["chat"]!!.jsonObject["id"]?.jsonPrimitive?.content)
      assertEquals(2, chatPayload["chatMessages"]!!.jsonArray.size)

      val gen = client.post("/janitor/normal/generateAlpha") {
        header(HttpHeaders.Authorization, TEST_BEARER)
        contentType(ContentType.Application.Json)
        setBody("""{"chat":{"character_id":"$FOLLOWED_HIDDEN_CHARACTER_ID"}}""")
      }
      assertEquals(HttpStatusCode.OK, gen.status)
      val genMessages = parseObject(gen.bodyAsText())["messages"]!!.jsonArray
      val prompt = genMessages[0].jsonObject["content"]!!.jsonPrimitive.content
      assertTrue(prompt.contains("<persona>Stub hidden personality for Followed Character Three.</persona>"))

      val deleted = client.delete("/janitor/normal/hampter/chats/$chatId") {
        header(HttpHeaders.Authorization, TEST_BEARER)
      }
      assertEquals(HttpStatusCode.OK, deleted.status)
      val afterDelete = client.get("/janitor/normal/hampter/chats/$chatId") {
        header(HttpHeaders.Authorization, TEST_BEARER)
      }
      assertEquals(HttpStatusCode.NotFound, afterDelete.status)

      val lines = record.read().lines().filter(String::isNotBlank).map(::parseObject)
      assertTrue(lines.any {
        it.text("method") == "DELETE" && it.text("path") == "/janitor/normal/hampter/chats/$chatId"
      })
    }

  @Test
  fun `root paths serve login avatars and failure modes keep their status codes`() = stubHostTest(folder) {
    val login = client.get("/login")
    assertEquals(HttpStatusCode.OK, login.status)
    val loginHtml = login.bodyAsText()
    assertTrue(loginHtml.contains("sb-stub-auth-token"))
    assertTrue(loginHtml.contains("location.href='home'"))

    val home = client.get("/home")
    assertEquals(HttpStatusCode.OK, home.status)
    assertEquals(HttpStatusCode.OK, client.get("/janitor/normal/home").status)

    val avatar = client.get("/bot-avatars/test.png")
    assertEquals(HttpStatusCode.OK, avatar.status)
    assertEquals(ContentType.Image.PNG, avatar.contentType()?.withoutParameters())
    assertTrue(avatar.bodyAsBytes().isNotEmpty())

    assertEquals(HttpStatusCode.InternalServerError, client.get("/janitor/500/hampter/characters").status)
    assertEquals(HttpStatusCode.Forbidden, client.get("/janitor/html-check/hampter/characters").status)
    assertEquals(HttpStatusCode.Unauthorized, client.get("/janitor/401/hampter/characters").status)
  }
}
