package dev.marzahn.gloriana.stubhost

import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

internal const val STUB_USER_ID = "stub-user-0001"

internal data class StubChat(
  val id: String,
  val characterId: String,
  val createdAt: String,
  val nonce: String? = null,
)

internal class JanitorStubState {
  private val nextId = AtomicInteger(0)
  private val chats = ConcurrentHashMap<String, StubChat>()

  fun createChat(characterId: String): StubChat {
    val id = "stub-chat-${nextId.incrementAndGet()}"
    return StubChat(id = id, characterId = characterId, createdAt = Instant.now().toString()).also {
      chats[id] = it
    }
  }

  fun chat(id: String): StubChat? = chats[id]

  fun recordNonce(id: String, nonce: String): Boolean =
    chats.computeIfPresent(id) { _, existing -> existing.copy(nonce = nonce) } != null

  fun deleteChat(id: String): Boolean = chats.remove(id) != null
}

internal suspend fun ApplicationCall.respondChatRoute(
  method: HttpMethod,
  normalized: String,
  body: String,
  state: JanitorStubState,
) {
  if (!hasBearerAuth()) return respondJson(JANITOR_UNAUTHORIZED_BODY, HttpStatusCode.Unauthorized)
  val parts = normalized.removePrefix("/hampter/chats").trim('/').split('/').filter(String::isNotEmpty)
  when {
    parts.isEmpty() && method == HttpMethod.Post -> createStubChat(body, state)
    parts.size == 1 && method == HttpMethod.Get -> getStubChat(parts[0], state)
    parts.size == 1 && method == HttpMethod.Delete -> deleteStubChat(parts[0], state)
    parts.size == 2 && parts[1] == "messages" && method == HttpMethod.Post ->
      postStubChatMessage(parts[0], body, state)
    else -> respondJson(JANITOR_NOT_FOUND_BODY, HttpStatusCode.NotFound)
  }
}

internal suspend fun ApplicationCall.respondGenerateAlpha(body: String) {
  if (!hasBearerAuth()) return respondJson(JANITOR_UNAUTHORIZED_BODY, HttpStatusCode.Unauthorized)
  val characterId = parseJsonObject(body)
    ?.get("chat")?.jsonObject
    ?.get("character_id")?.jsonPrimitive?.contentOrNull
  val def = characterId?.let(JanitorFixtures::hiddenDefinition)
    ?: return respondJson(JANITOR_NOT_FOUND_BODY, HttpStatusCode.NotFound)
  val prompt = "You are in a roleplay. " +
    "<persona>${def.personality}</persona>" +
    "<scenario>${def.scenario}</scenario>" +
    "<example_dialogs>${def.exampleDialogs}</example_dialogs>"
  val payload = buildJsonObject {
    put(
      "messages",
      buildJsonArray {
        add(
          buildJsonObject {
            put("role", "system")
            put("content", prompt)
          },
        )
      },
    )
  }.toString()
  respondJson(payload, HttpStatusCode.OK)
}

private suspend fun ApplicationCall.createStubChat(body: String, state: JanitorStubState) {
  val characterId = parseJsonObject(body)?.get("character_id")?.jsonPrimitive?.contentOrNull
    ?.takeIf(String::isNotBlank)
    ?: return respondJson("""{"message":"character_id required","statusCode":400}""", HttpStatusCode.BadRequest)
  val created = state.createChat(characterId)
  respondJson(buildJsonObject { put("id", created.id) }.toString(), HttpStatusCode.OK)
}

private suspend fun ApplicationCall.postStubChatMessage(chatId: String, body: String, state: JanitorStubState) {
  val message = parseJsonObject(body)?.get("message")?.jsonPrimitive?.contentOrNull.orEmpty()
  if (state.recordNonce(chatId, message)) {
    respondJson("{}", HttpStatusCode.OK)
  } else {
    respondJson(JANITOR_NOT_FOUND_BODY, HttpStatusCode.NotFound)
  }
}

private suspend fun ApplicationCall.getStubChat(chatId: String, state: JanitorStubState) {
  val chat = state.chat(chatId) ?: return respondJson(JANITOR_NOT_FOUND_BODY, HttpStatusCode.NotFound)
  val greeting = JanitorFixtures.hiddenDefinition(chat.characterId)?.greeting ?: "Hello."
  val payload = buildJsonObject {
    put(
      "chat",
      buildJsonObject {
        put("id", chat.id)
        put("character_id", chat.characterId)
        put("user_id", STUB_USER_ID)
        put("created_at", chat.createdAt)
      },
    )
    put("profile", buildJsonObject { put("id", STUB_USER_ID) })
    put(
      "chatMessages",
      buildJsonArray {
        add(buildJsonObject {
          put("is_bot", true)
          put("message", greeting)
        })
        chat.nonce?.let { nonce ->
          add(buildJsonObject {
            put("is_bot", false)
            put("message", nonce)
          })
        }
      },
    )
  }.toString()
  respondJson(payload, HttpStatusCode.OK)
}

private suspend fun ApplicationCall.deleteStubChat(chatId: String, state: JanitorStubState) {
  if (state.deleteChat(chatId)) {
    respondJson("{}", HttpStatusCode.OK)
  } else {
    respondJson(JANITOR_NOT_FOUND_BODY, HttpStatusCode.NotFound)
  }
}

private fun parseJsonObject(body: String): JsonObject? =
  runCatching { wireJson.parseToJsonElement(body) as? JsonObject }.getOrNull()
