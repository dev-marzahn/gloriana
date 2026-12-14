package dev.marzahn.gloriana.logic.janitor

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal val janitorJson = Json {
  ignoreUnknownKeys = true
  isLenient = false
}

@Serializable
internal data class JanitorPageDto(
  val data: List<JanitorListItemDto>,
  val page: Int,
  val size: Int,
  val total: Int = 0,
  @SerialName("filtered_total") val filteredTotal: Int = 0,
  @SerialName("pagination_limit") val paginationLimit: Int = 10_000,
  @SerialName("total_relation") val totalRelation: String = "eq",
)

@Serializable
internal data class JanitorTagDto(
  val id: Int? = null,
  val name: String? = null,
  val slug: String? = null,
)

@Serializable
internal data class JanitorStatsDto(
  val chat: Long = 0L,
  val message: Long = 0L,
)

@Serializable
internal data class JanitorListItemDto(
  val id: String,
  val name: String? = null,
  val avatar: String? = null,
  val description: String? = null,
  @SerialName("creator_id") val creatorId: String? = null,
  @SerialName("creator_name") val creatorName: String? = null,
  val tags: List<JanitorTagDto>? = null,
  @SerialName("custom_tags") val customTags: List<String>? = null,
  val stats: JanitorStatsDto? = null,
  @SerialName("total_tokens") val totalTokens: Int = 0,
  @SerialName("is_nsfw") val isNsfw: Boolean = false,
  val showdefinition: Boolean = false,
)

@Serializable
internal data class JanitorScriptMetaDto(
  val id: String,
  val type: String? = null,
  @SerialName("is_public") val isPublic: Boolean = false,
  val title: String? = null,
)

@Serializable
internal data class JanitorTokenCountsDto(
  @SerialName("personality_tokens") val personalityTokens: Int = 0,
  @SerialName("scenario_tokens") val scenarioTokens: Int = 0,
  @SerialName("first_message_tokens") val firstMessageTokens: Int = 0,
  @SerialName("example_dialog_tokens") val exampleDialogTokens: Int = 0,
  @SerialName("total_tokens") val totalTokens: Int = 0,
)

@Serializable
internal data class JanitorCharacterDto(
  val id: String,
  val name: String? = null,
  @SerialName("chat_name") val chatName: String? = null,
  val avatar: String? = null,
  val description: String? = null,
  @SerialName("creator_id") val creatorId: String? = null,
  @SerialName("creator_name") val creatorName: String? = null,
  val tags: List<JanitorTagDto>? = null,
  @SerialName("custom_tags") val customTags: List<String>? = null,
  val showdefinition: Boolean = false,
  @SerialName("allow_proxy") val allowProxy: Boolean = true,
  val personality: String? = null,
  val scenario: String? = null,
  @SerialName("first_message") val firstMessage: String? = null,
  @SerialName("first_messages") val firstMessages: List<String>? = null,
  @SerialName("example_dialogs") val exampleDialogs: String? = null,
  @SerialName("token_counts") val tokenCounts: JanitorTokenCountsDto? = null,
  val scripts: List<JanitorScriptMetaDto>? = null,
)

@Serializable
internal data class JanitorScriptPayloadDto(
  val id: String,
  val type: String? = null,
  val title: String? = null,
  val description: String? = null,
  @SerialName("is_public") val isPublic: Boolean = false,
  @SerialName("is_code_public") val isCodePublic: Boolean = false,
  val script: JsonElement? = null,
  val settings: JsonElement? = null,
)

@Serializable
internal data class CreateChatRequestDto(
  @SerialName("character_id") val characterId: String,
)

@Serializable
internal data class CreateChatResponseDto(
  val id: String? = null,
  val chatId: String? = null,
  val chat: JsonObject? = null,
)

@Serializable
internal data class ProbeMessageMetadataDto(
  @SerialName("persona_id") val personaId: String? = null,
)

@Serializable
internal data class ProbeMessageRequestDto(
  @SerialName("is_bot") val isBot: Boolean = false,
  @SerialName("is_main") val isMain: Boolean = true,
  @SerialName("chat_id") val chatId: String,
  @SerialName("character_id") val characterId: String,
  val message: String,
  val metadata: ProbeMessageMetadataDto = ProbeMessageMetadataDto(),
)

@Serializable
internal data class GenerateAlphaMessageDto(
  val role: String? = null,
  val content: String? = null,
)

@Serializable
internal data class GenerateAlphaResponseDto(
  val messages: List<GenerateAlphaMessageDto>? = null,
)
