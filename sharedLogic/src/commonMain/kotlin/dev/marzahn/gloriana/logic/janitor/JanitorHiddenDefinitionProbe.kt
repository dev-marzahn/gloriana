package dev.marzahn.gloriana.logic.janitor

import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import io.ktor.http.Url
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal const val DUMMY_WRAPPER_CHARACTER_ID = "fb2243b3-6ed6-4722-8935-4fca69bfc420"
private const val DEAD_PROXY_URL = "https://proxy.invalid"
private const val DEAD_PROXY_DUMMY = "TEST"
private const val CLEANUP_WINDOW_SECONDS = 300L
private const val HTTP_NOT_FOUND = 404
private const val HTTP_GONE = 410

internal data class ProbeRunResult(
  val systemPrompt: String,
  val openingGreeting: String?,
  val leftoverChatOnAccount: Boolean,
)

internal data class HiddenExtractWithCleanup(
  val definition: ExtractedDefinition,
  val leftoverChatOnAccount: Boolean,
)

internal class JanitorHiddenDefinitionProbe(
  private val http: JanitorHttp,
  private val wrapperStore: JanitorWrapperStore,
  private val clock: UpdatedAtClock,
  private val nonceFactory: () -> String = { Uuid.random().toString() },
) {
  suspend fun extract(
    apiBase: Url,
    character: JanitorCharacterDto,
    bearerToken: String,
  ): JanitorOutcome<HiddenExtractWithCleanup> = if (!character.allowProxy) {
    JanitorOutcome.Failed(JanitorFailure.ProxyDisabled)
  } else {
    runProbe(apiBase, character.id, bearerToken).flatMap { targetProbe ->
      parseOrLearn(apiBase, character, bearerToken, targetProbe)
    }
  }

  private suspend fun parseOrLearn(
    apiBase: Url,
    character: JanitorCharacterDto,
    bearerToken: String,
    targetProbe: ProbeRunResult,
  ): JanitorOutcome<HiddenExtractWithCleanup> {
    val cached = wrapperStore.read()
      ?.parse(targetProbe.systemPrompt)
      ?.takeIf { matchesTokenCounts(it, character.tokenCounts) }
    if (cached != null) {
      return JanitorOutcome.Success(
        HiddenExtractWithCleanup(
          definition = cached.copy(openingGreeting = targetProbe.openingGreeting),
          leftoverChatOnAccount = targetProbe.leftoverChatOnAccount,
        ),
      )
    }
    return learnWrapper(apiBase, bearerToken)
      .withLeftover(targetProbe.leftoverChatOnAccount)
      .flatMap { (wrapper, dummyLeftover) ->
        val totalLeftover = targetProbe.leftoverChatOnAccount || dummyLeftover
        val parsed = wrapper.parse(targetProbe.systemPrompt)
          ?.takeIf { matchesTokenCounts(it, character.tokenCounts) }
        if (parsed != null) {
          JanitorOutcome.Success(
            HiddenExtractWithCleanup(
              definition = parsed.copy(openingGreeting = targetProbe.openingGreeting),
              leftoverChatOnAccount = totalLeftover,
            ),
          )
        } else {
          JanitorOutcome.Failed(JanitorFailure.Unreadable, totalLeftover)
        }
      }
  }

  private suspend fun learnWrapper(
    apiBase: Url,
    bearerToken: String,
  ): JanitorOutcome<Pair<JanitorWrapper, Boolean>> {
    val dummyUrl = apiUrl(apiBase, "hampter", "characters", DUMMY_WRAPPER_CHARACTER_ID)
    val dummyOutcome = when (val fetched = http.getJson(dummyUrl, bearerToken, JanitorCharacterDto.serializer())) {
      is JanitorOutcome.Failed -> mapDummyGoneToUnreadable(fetched)
      is JanitorOutcome.Success -> fetched
    }
    return dummyOutcome.flatMap { dummyDto ->
      runProbe(apiBase, DUMMY_WRAPPER_CHARACTER_ID, bearerToken).flatMap { dummyProbe ->
        val learned = JanitorWrapper.learnFrom(dummyProbe.systemPrompt, dummyDto)
        if (learned != null) {
          wrapperStore.write(learned)
          JanitorOutcome.Success(learned to dummyProbe.leftoverChatOnAccount)
        } else {
          JanitorOutcome.Failed(JanitorFailure.Unreadable, dummyProbe.leftoverChatOnAccount)
        }
      }
    }
  }

  private suspend fun runProbe(
    apiBase: Url,
    expectedCharacterId: String,
    bearerToken: String,
  ): JanitorOutcome<ProbeRunResult> {
    val runStartSeconds = clock.nowEpochSeconds()
    val nonce = nonceFactory()
    val createdChat = createTemporaryChat(apiBase, expectedCharacterId, bearerToken)
    val chatId = when (createdChat) {
      is JanitorOutcome.Failed -> return createdChat
      is JanitorOutcome.Success -> createdChat.value
    }

    var fetchedChatPayload: JsonObject? = null
    var leftover = false
    val probeOutcome = try {
      sendProbeAndGenerate(apiBase, chatId, expectedCharacterId, nonce, bearerToken) { payload ->
        fetchedChatPayload = payload
      }
    } finally {
      withContext(NonCancellable) {
        val deleted = cleanupTemporaryChat(
          apiBase = apiBase,
          chatId = chatId,
          expectedCharacterId = expectedCharacterId,
          nonce = nonce,
          runStartSeconds = runStartSeconds,
          fetchedPayload = fetchedChatPayload,
          bearerToken = bearerToken,
        )
        if (!deleted) leftover = true
      }
    }

    return when (probeOutcome) {
      is JanitorOutcome.Failed -> JanitorOutcome.Failed(probeOutcome.failure, leftover)
      is JanitorOutcome.Success -> JanitorOutcome.Success(
        ProbeRunResult(
          systemPrompt = probeOutcome.value.first,
          openingGreeting = probeOutcome.value.second,
          leftoverChatOnAccount = leftover,
        ),
      )
    }
  }

  private suspend fun createTemporaryChat(
    apiBase: Url,
    expectedCharacterId: String,
    bearerToken: String,
  ): JanitorOutcome<String> {
    val createBody = janitorJson.encodeToString(
      CreateChatRequestDto.serializer(),
      CreateChatRequestDto(expectedCharacterId),
    )
    return http.postJson(
      url = apiUrl(apiBase, "hampter", "chats"),
      token = bearerToken,
      jsonBody = createBody,
      serializer = CreateChatResponseDto.serializer(),
    ).flatMap { dto ->
      val id = dto.chatId?.takeIf(String::isNotBlank)
        ?: dto.id?.takeIf(String::isNotBlank)
        ?: (dto.chat?.get("id") as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
      if (id != null) JanitorOutcome.Success(id) else JanitorOutcome.Failed(JanitorFailure.Unreadable)
    }
  }

  private suspend fun sendProbeAndGenerate(
    apiBase: Url,
    chatId: String,
    expectedCharacterId: String,
    nonce: String,
    bearerToken: String,
    onChatPayload: (JsonObject) -> Unit,
  ): JanitorOutcome<Pair<String, String?>> =
    postProbeMessage(apiBase, chatId, expectedCharacterId, nonce, bearerToken).flatMap {
      http.getJsonObject(apiUrl(apiBase, "hampter", "chats", chatId), bearerToken).flatMap { chatPayload ->
        onChatPayload(chatPayload)
        callGenerateAlpha(apiBase, chatPayload, bearerToken).map { systemPrompt ->
          systemPrompt to extractOpeningBotGreeting(chatPayload)
        }
      }
    }

  private suspend fun postProbeMessage(
    apiBase: Url,
    chatId: String,
    expectedCharacterId: String,
    nonce: String,
    bearerToken: String,
  ): JanitorOutcome<Unit> {
    val msgBody = janitorJson.encodeToString(
      ProbeMessageRequestDto.serializer(),
      ProbeMessageRequestDto(chatId = chatId, characterId = expectedCharacterId, message = nonce),
    )
    return http.postUnit(apiUrl(apiBase, "hampter", "chats", chatId, "messages"), bearerToken, msgBody)
  }

  private suspend fun callGenerateAlpha(
    apiBase: Url,
    chatPayload: JsonObject,
    bearerToken: String,
  ): JanitorOutcome<String> = http.postJson(
    url = apiUrl(apiBase, "generateAlpha"),
    token = bearerToken,
    jsonBody = buildGenerateAlphaPayload(chatPayload),
    serializer = GenerateAlphaResponseDto.serializer(),
  ).flatMap { dto ->
    val prompt = dto.messages.orEmpty()
      .firstOrNull { it.role == "system" }
      ?.content
      ?.takeIf(String::isNotEmpty)
    if (prompt != null) JanitorOutcome.Success(prompt) else JanitorOutcome.Failed(JanitorFailure.Unreadable)
  }

  private suspend fun cleanupTemporaryChat(
    apiBase: Url,
    chatId: String,
    expectedCharacterId: String,
    nonce: String,
    runStartSeconds: Long,
    fetchedPayload: JsonObject?,
    bearerToken: String,
  ): Boolean {
    val payload = fetchedPayload
      ?: (http.getJsonObject(apiUrl(apiBase, "hampter", "chats", chatId), bearerToken) as? JanitorOutcome.Success)
        ?.value
    val verified = payload != null && verifyCleanupGuards(
      payload = payload,
      expectedChatId = chatId,
      expectedCharacterId = expectedCharacterId,
      expectedNonce = nonce,
      runStartSeconds = runStartSeconds,
      nowSeconds = clock.nowEpochSeconds(),
    )
    if (!verified) return false
    return when (val deleted = http.delete(apiUrl(apiBase, "hampter", "chats", chatId), bearerToken)) {
      is JanitorOutcome.Success -> true
      is JanitorOutcome.Failed -> deleted.failure.isNotFoundOrGone()
    }
  }
}

private fun JanitorFailure.isNotFoundOrGone(): Boolean =
  this is JanitorFailure.HostError && (status == HTTP_NOT_FOUND || status == HTTP_GONE)

private fun mapDummyGoneToUnreadable(failed: JanitorOutcome.Failed): JanitorOutcome.Failed =
  if (failed.failure.isNotFoundOrGone()) {
    JanitorOutcome.Failed(JanitorFailure.Unreadable, failed.leftoverChatOnAccount)
  } else {
    failed
  }

private fun extractOpeningBotGreeting(chatPayload: JsonObject): String? {
  val messages = chatPayload["chatMessages"] as? JsonArray ?: return null
  return messages.mapNotNull { it as? JsonObject }
    .firstOrNull { (it["is_bot"] as? JsonPrimitive)?.booleanOrNull == true }
    ?.let { (it["message"] as? JsonPrimitive)?.contentOrNull }
}

private fun buildGenerateAlphaPayload(chatPayload: JsonObject): String = buildJsonObject {
  chatPayload["chat"]?.let { put("chat", it) }
  chatPayload["chatMessages"]?.let { put("chatMessages", it) }
  put("clientPlatform", "web")
  put("generateMode", "NEW")
  put("generateType", "CHAT")
  put("forcedPromptGenerationCacheRefetch", true)
  put(
    "userConfig",
    buildJsonObject {
      put("api", "openai")
      put("open_ai_mode", "proxy")
      put("open_ai_reverse_proxy", DEAD_PROXY_URL)
      put("openAiModel", DEAD_PROXY_DUMMY)
      put("reverseProxyKey", DEAD_PROXY_DUMMY)
    },
  )
}.toString()

private fun verifyCleanupGuards(
  payload: JsonObject,
  expectedChatId: String,
  expectedCharacterId: String,
  expectedNonce: String,
  runStartSeconds: Long,
  nowSeconds: Long,
): Boolean {
  val chat = payload["chat"] as? JsonObject ?: return false
  val idsMatch = (chat["id"] as? JsonPrimitive)?.contentOrNull == expectedChatId &&
    (chat["character_id"] as? JsonPrimitive)?.contentOrNull == expectedCharacterId
  val createdAtSeconds = parseCreatedAtEpochSeconds(chat)
  val timeOk = createdAtSeconds != null &&
    createdAtSeconds >= runStartSeconds - CLEANUP_WINDOW_SECONDS &&
    createdAtSeconds <= nowSeconds + CLEANUP_WINDOW_SECONDS
  val chatUserId = (chat["user_id"] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
  val profileUserId = ((payload["profile"] as? JsonObject)?.get("id") as? JsonPrimitive)
    ?.contentOrNull
    ?.takeIf(String::isNotBlank)
  val ownerOk = chatUserId != null && profileUserId != null && chatUserId == profileUserId
  val messages = (payload["chatMessages"] as? JsonArray).orEmpty()
  val hasNonce = messages.mapNotNull { it as? JsonObject }.any { msg ->
    (msg["message"] as? JsonPrimitive)?.contentOrNull == expectedNonce
  }
  return idsMatch && timeOk && ownerOk && hasNonce
}

private fun parseCreatedAtEpochSeconds(chat: JsonObject): Long? {
  val raw = (chat["created_at"] as? JsonPrimitive)?.contentOrNull ?: return null
  return runCatching { Instant.parse(raw).epochSeconds }.getOrNull()
}

private fun matchesTokenCounts(definition: ExtractedDefinition, counts: JanitorTokenCountsDto?): Boolean =
  counts == null || (
    (counts.personalityTokens <= 0 || definition.description.isNotBlank()) &&
      (counts.scenarioTokens <= 0 || definition.scenario.isNotBlank()) &&
      (counts.exampleDialogTokens <= 0 || definition.exampleDialogs.isNotBlank())
    )
