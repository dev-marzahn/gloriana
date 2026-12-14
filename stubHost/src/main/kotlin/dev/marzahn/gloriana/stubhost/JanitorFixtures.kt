package dev.marzahn.gloriana.stubhost

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal const val DUMMY_WRAPPER_CHARACTER_ID = "fb2243b3-6ed6-4722-8935-4fca69bfc420"
internal const val FOLLOWED_HIDDEN_CHARACTER_ID = "followed-char-3"
internal const val POPULAR_HIDDEN_CHARACTER_ID = "0d97bea1-eb06-4093-a470-c7945d14a58a"
private const val HIDDEN_PERSONALITY_TOKENS = 20
private const val HIDDEN_SCENARIO_TOKENS = 15
private const val HIDDEN_GREETING_TOKENS = 10
private const val HIDDEN_EXAMPLE_TOKENS = 15
private const val HIDDEN_TOTAL_TOKENS = 60

internal data class HiddenStubDefinition(
  val personality: String,
  val scenario: String,
  val exampleDialogs: String,
  val greeting: String,
)

internal object JanitorFixtures {
  val listPopularPage1: String by lazy { loadResource("list_popular_page1.json") }
  val listFollowingPage1: String by lazy { loadResource("list_following_page1.json") }
  val listFollowingPage2: String by lazy { loadResource("list_following_page2.json") }
  val listFollowingEmpty: String by lazy { loadResource("list_following_empty.json") }

  val stubPngBytes: ByteArray = byteArrayOf(
    0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
    0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
    0x08, 0x02, 0x00, 0x00, 0x00, 0x90.toByte(), 0x77, 0x53,
    0xDE.toByte(), 0x00, 0x00, 0x00, 0x0C, 0x49, 0x44, 0x41,
    0x54, 0x08, 0xD7.toByte(), 0x63, 0x60, 0x60, 0x60, 0x00,
    0x00, 0x00, 0x04, 0x00, 0x01, 0x27, 0x34, 0x27,
    0x0A, 0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E,
    0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte(),
  )

  private val hiddenDefinitions: Map<String, HiddenStubDefinition> = mapOf(
    DUMMY_WRAPPER_CHARACTER_ID to HiddenStubDefinition(
      personality = "Stub dummy personality text.",
      scenario = "Stub dummy scenario text.",
      exampleDialogs = "Stub dummy example dialog.",
      greeting = "Stub dummy greeting.",
    ),
    FOLLOWED_HIDDEN_CHARACTER_ID to HiddenStubDefinition(
      personality = "Stub hidden personality for Followed Character Three.",
      scenario = "Stub hidden scenario for Followed Character Three.",
      exampleDialogs = "Stub hidden example dialog for Followed Character Three.",
      greeting = "Stub hidden greeting for Followed Character Three.",
    ),
    POPULAR_HIDDEN_CHARACTER_ID to HiddenStubDefinition(
      personality = "Stub hidden personality for Willson.",
      scenario = "Stub hidden scenario for Willson.",
      exampleDialogs = "Stub hidden example dialog for Willson.",
      greeting = "Stub hidden greeting for Willson.",
    ),
  )

  private val templateCard: JsonObject by lazy {
    wireJson.parseToJsonElement(loadResource("card_public_with_definition.json")).jsonObject
  }

  private val recordedCardsById: Map<String, String> by lazy {
    listOf(
      "card_public_with_definition.json",
      "card_hidden_def.json",
      "card_public_sfw.json",
      "card_public_custom_tags.json",
      "card_public_with_lorebook.json",
    ).associate { file ->
      val raw = loadResource(file)
      val id = wireJson.parseToJsonElement(raw).jsonObject["id"]?.jsonPrimitive?.content.orEmpty()
      id to raw
    }
  }

  private val scriptsById: Map<String, String> by lazy {
    val raw = loadResource("script_lorebook_public.json")
    val id = wireJson.parseToJsonElement(raw).jsonObject["id"]?.jsonPrimitive?.content.orEmpty()
    mapOf(id to raw)
  }

  private val followingItemsById: Map<String, JsonObject> by lazy {
    val page1 = wireJson.parseToJsonElement(listFollowingPage1).jsonObject["data"]?.jsonArray.orEmpty()
    val page2 = wireJson.parseToJsonElement(listFollowingPage2).jsonObject["data"]?.jsonArray.orEmpty()
    (page1 + page2).map { it.jsonObject }.associateBy { it["id"]?.jsonPrimitive?.content.orEmpty() }
  }

  fun hiddenDefinition(characterId: String): HiddenStubDefinition? = hiddenDefinitions[characterId]

  fun scriptJson(id: String): String? = scriptsById[id]

  fun characterJson(id: String): String? = when (id) {
    DUMMY_WRAPPER_CHARACTER_ID -> dummyWrapperCharacterJson()
    FOLLOWED_HIDDEN_CHARACTER_ID -> followingItemsById[id]?.let(::buildHiddenCharacterJson)
    else -> followingItemsById[id]?.let(::buildPublicFollowingCharacterJson) ?: recordedCardsById[id]
  }

  private fun dummyWrapperCharacterJson(): String {
    val def = hiddenDefinitions.getValue(DUMMY_WRAPPER_CHARACTER_ID)
    return mergeCard(
      templateCard,
      mapOf(
        "id" to JsonPrimitive(DUMMY_WRAPPER_CHARACTER_ID),
        "name" to JsonPrimitive("Wrapper Dummy"),
        "chat_name" to JsonPrimitive("Wrapper Dummy"),
        "showdefinition" to JsonPrimitive(true),
        "allow_proxy" to JsonPrimitive(true),
        "personality" to JsonPrimitive(def.personality),
        "scenario" to JsonPrimitive(def.scenario),
        "example_dialogs" to JsonPrimitive(def.exampleDialogs),
        "first_message" to JsonPrimitive(def.greeting),
        "first_messages" to JsonArray(emptyList()),
        "scripts" to JsonArray(emptyList()),
      ),
    ).toString()
  }

  private fun buildPublicFollowingCharacterJson(item: JsonObject): String {
    val name = item["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
    return mergeCard(
      templateCard,
      followingFields(item) + mapOf(
        "showdefinition" to JsonPrimitive(true),
        "allow_proxy" to JsonPrimitive(true),
        "personality" to JsonPrimitive("Stub public personality for $name."),
        "scenario" to JsonPrimitive("Stub public scenario for $name."),
        "example_dialogs" to JsonPrimitive("Stub public example dialog for $name."),
        "first_message" to JsonPrimitive("Stub public greeting for $name."),
        "first_messages" to JsonArray(emptyList()),
        "scripts" to JsonArray(emptyList()),
      ),
    ).toString()
  }

  private fun buildHiddenCharacterJson(item: JsonObject): String = mergeCard(
    templateCard,
    followingFields(item) + mapOf(
      "showdefinition" to JsonPrimitive(false),
      "allow_proxy" to JsonPrimitive(true),
      "personality" to JsonNull,
      "scenario" to JsonNull,
      "example_dialogs" to JsonNull,
      "first_message" to JsonNull,
      "first_messages" to JsonArray(emptyList()),
      "scripts" to JsonArray(emptyList()),
      "token_counts" to buildJsonObject {
        put("personality_tokens", HIDDEN_PERSONALITY_TOKENS)
        put("scenario_tokens", HIDDEN_SCENARIO_TOKENS)
        put("first_message_tokens", HIDDEN_GREETING_TOKENS)
        put("example_dialog_tokens", HIDDEN_EXAMPLE_TOKENS)
        put("total_tokens", HIDDEN_TOTAL_TOKENS)
      },
    ),
  ).toString()

  private fun followingFields(item: JsonObject): Map<String, JsonElement> {
    val name = item["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
    return buildMap {
      listOf("id", "name", "creator_id", "creator_name", "avatar", "description", "tags", "custom_tags").forEach {
        item[it]?.let { value -> put(it, value) }
      }
      put("chat_name", JsonPrimitive(name))
    }
  }

  private fun mergeCard(base: JsonObject, overrides: Map<String, JsonElement>): JsonObject =
    JsonObject(base.toMutableMap().apply { putAll(overrides) })

  private fun loadResource(name: String): String {
    val stream = requireNotNull(JanitorFixtures::class.java.getResourceAsStream("/janitor/$name")) {
      "Missing stub fixture /janitor/$name"
    }
    return stream.bufferedReader().use { it.readText() }
  }
}
