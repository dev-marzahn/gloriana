package dev.marzahn.gloriana.logic.janitor

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val ATTRIBUTION_TAIL = Regex("""\n{0,3}\s*created by[^\n]*janitorai\.com\s*$""", RegexOption.IGNORE_CASE)

internal data class ExtractedDefinition(
  val description: String,
  val scenario: String,
  val exampleDialogs: String,
  val openingGreeting: String? = null,
)

internal fun mapPage(dto: JanitorPageDto, hosts: JanitorHosts): JanitorPage {
  val items = dto.data.map { item ->
    JanitorResult(
      id = item.id,
      name = item.name?.trim().orEmpty(),
      creatorName = item.creatorName?.trim().orEmpty(),
      creatorId = item.creatorId?.trim().orEmpty(),
      description = item.description.orEmpty(),
      avatarUrl = hosts.buildAvatarUrl(item.avatar, BROWSE_AVATAR_WIDTH),
      tags = joinTags(item.tags, item.customTags),
      isNsfw = item.isNsfw,
      totalTokens = item.totalTokens,
      chatCount = item.stats?.chat ?: 0L,
      messageCount = item.stats?.message ?: 0L,
    )
  }
  val cap = minOf(dto.filteredTotal, dto.paginationLimit)
  val shownCount = dto.page.toLong() * dto.size.toLong()
  val hasMore = dto.size > 0 && items.size == dto.size && shownCount < cap.toLong()
  val reachedPaginationLimit = !hasMore &&
    dto.paginationLimit > 0 &&
    dto.filteredTotal > dto.paginationLimit &&
    shownCount >= dto.paginationLimit.toLong()
  return JanitorPage(
    items = items,
    page = dto.page,
    hasMore = hasMore,
    reachedPaginationLimit = reachedPaginationLimit,
  )
}

internal fun mapPreview(dto: JanitorCharacterDto, hosts: JanitorHosts): JanitorPreview = JanitorPreview(
  id = dto.id,
  name = resolveCharacterName(dto.name, dto.chatName),
  creatorName = dto.creatorName?.trim().orEmpty(),
  creatorId = dto.creatorId?.trim().orEmpty(),
  description = dto.description.orEmpty(),
  avatarUrl = hosts.buildAvatarUrl(dto.avatar, BROWSE_AVATAR_WIDTH),
  tags = joinTags(dto.tags, dto.customTags),
  definitionHidden = !dto.showdefinition,
  allowProxy = dto.allowProxy,
  hasPrivateLorebook = dto.scripts.orEmpty().any { it.type == "lorebook" && !it.isPublic },
)

internal fun buildCharacterCardJson(
  character: JanitorCharacterDto,
  extracted: ExtractedDefinition? = null,
  characterBook: JsonObject? = null,
): JsonObject {
  val name = resolveCharacterName(character.name, character.chatName)
  val description = stripJanitorAttribution(extracted?.description ?: character.personality)
  val scenario = stripJanitorAttribution(extracted?.scenario ?: character.scenario)
  val mesExample = stripJanitorAttribution(extracted?.exampleDialogs ?: character.exampleDialogs)
  val greetings = collectFirstMessages(character.firstMessage, character.firstMessages, extracted?.openingGreeting)
  val firstMes = greetings.firstOrNull().orEmpty()
  val alternateGreetings = greetings.drop(1)
  val tags = joinTags(character.tags, character.customTags)
  val creator = buildCreatorValue(character.creatorName, character.creatorId)
  val version = "$JANITOR_API_ORIGIN/characters/${character.id}"

  val data = buildJsonObject {
    put("name", name)
    put("description", description)
    put("personality", "")
    put("scenario", scenario)
    put("first_mes", firstMes)
    put("mes_example", mesExample)
    put("creator_notes", character.description.orEmpty())
    put("system_prompt", "")
    put("post_history_instructions", "")
    put("alternate_greetings", JsonArray(alternateGreetings.map(::JsonPrimitive)))
    put("tags", JsonArray(tags.map(::JsonPrimitive)))
    put("creator", creator)
    put("character_version", version)
    put("extensions", JsonObject(emptyMap()))
    if (characterBook != null) put("character_book", characterBook)
  }
  return buildJsonObject {
    put("spec", "chara_card_v2")
    put("spec_version", "2.0")
    put("data", data)
  }
}

internal fun resolveCharacterName(name: String?, chatName: String?): String =
  name?.takeIf(String::isNotBlank) ?: chatName?.takeIf(String::isNotBlank).orEmpty()

internal fun stripJanitorAttribution(raw: String?): String {
  if (raw.isNullOrEmpty()) return ""
  return ATTRIBUTION_TAIL.replace(raw, "").trim()
}

internal fun collectFirstMessages(
  firstMessage: String?,
  firstMessages: List<String>?,
  extraGreeting: String? = null,
): List<String> = buildList {
  firstMessage?.let(::add)
  extraGreeting?.let(::add)
  firstMessages?.let(::addAll)
}.map { raw -> stripJanitorAttribution(raw.replace("\r\n", "\n").replace("\r", "\n")) }
  .filter(String::isNotEmpty)
  .distinct()

internal fun joinTags(tags: List<JanitorTagDto>?, customTags: List<String>?): List<String> = buildList {
  tags.orEmpty().mapNotNullTo(this) { it.name }
  addAll(customTags.orEmpty())
}.map(String::trim)
  .filter(String::isNotEmpty)
  .distinct()

internal fun buildCreatorValue(creatorName: String?, creatorId: String?): String {
  val name = creatorName?.trim().orEmpty()
  val id = creatorId?.trim().orEmpty()
  val profileUrl = if (id.isNotEmpty()) "$JANITOR_API_ORIGIN/profiles/$id" else ""
  return when {
    name.isNotEmpty() && profileUrl.isNotEmpty() -> "$name\nlink: $profileUrl"
    name.isNotEmpty() -> name
    profileUrl.isNotEmpty() -> "link: $profileUrl"
    else -> ""
  }
}
