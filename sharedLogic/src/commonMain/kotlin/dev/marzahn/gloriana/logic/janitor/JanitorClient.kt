package dev.marzahn.gloriana.logic.janitor

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CardJsonWithAvatar
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.ImportStatusListener
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.files.InMemoryPickedFile
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import io.ktor.http.parseUrl
import kotlinx.serialization.json.JsonObject

private const val MILLIS_PER_SECOND = 1000L

class JanitorClient internal constructor(
  clients: JanitorHttpClients,
  switches: DebugSwitches,
  private val sessions: JanitorSessionProvider,
  wrapperStore: JanitorWrapperStore,
  private val characters: CharacterRepository,
  private val clock: UpdatedAtClock = UpdatedAtClock(),
) {
  private val hosts = JanitorHosts(switches)
  private val http = JanitorHttp(clients, hosts)
  private val probe = JanitorHiddenDefinitionProbe(http, wrapperStore, clock)

  suspend fun sessionState(): JanitorSessionLookup = when (val lookup = sessions.current()) {
    is JanitorSessionLookup.SignedIn ->
      if (lookup.session.expiresAt <= clock.nowEpochSeconds()) JanitorSessionLookup.SignedOut else lookup
    else -> lookup
  }

  suspend fun fetchAvatar(url: String): ByteArray? =
    parseUrl(url)?.takeIf(hosts::isAllowedHost)?.let { parsed ->
      (http.bytes(parsed) as? JanitorHttpBytes.Ok)?.bytes
    }

  suspend fun list(list: JanitorList, page: Int = 1): JanitorOutcome<JanitorPage> {
    require(page >= 1) { "page must be >= 1, was $page" }
    val querySpec = list.querySpec()
    return if (page >= 2 || querySpec.followingOnly) {
      withSession { apiBase, token ->
        val url = buildCharactersUrl(apiBase, page, querySpec.sort, query = null, querySpec.followingOnly)
        http.getJson(url, token, JanitorPageDto.serializer()).map { mapPage(it, hosts) }
      }
    } else {
      withOptionalSession { apiBase, token ->
        val url = buildCharactersUrl(apiBase, page, querySpec.sort, query = null, followingOnly = false)
        http.getJson(url, token, JanitorPageDto.serializer()).map { mapPage(it, hosts) }
      }
    }
  }

  suspend fun search(query: String, page: Int = 1): JanitorOutcome<JanitorPage> {
    require(page >= 1) { "page must be >= 1, was $page" }
    return withSession { apiBase, token ->
      val url = buildCharactersUrl(apiBase, page = page, sort = "relevance", query = query)
      http.getJson(url, token, JanitorPageDto.serializer()).map { mapPage(it, hosts) }
    }
  }

  suspend fun fetchPreview(id: String): JanitorOutcome<JanitorPreview> =
    withOptionalSession { apiBase, token ->
      val url = apiUrl(apiBase, "hampter", "characters", id)
      http.getJson(url, token, JanitorCharacterDto.serializer()).map { mapPreview(it, hosts) }
    }

  suspend fun fetchCard(id: String): JanitorOutcome<JanitorFetchedCard> =
    withSession { apiBase, token ->
      val url = apiUrl(apiBase, "hampter", "characters", id)
      http.getJson(url, token, JanitorCharacterDto.serializer()).flatMap { dto ->
        assembleFetchedCard(apiBase, dto, token)
      }
    }

  suspend fun importCard(
    id: String,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    listener: ImportStatusListener = ImportStatusListener { _, _ -> },
  ): JanitorImportOutcome = when (val fetched = fetchCard(id)) {
    is JanitorOutcome.Failed -> JanitorImportOutcome.Failed(fetched.failure, fetched.leftoverChatOnAccount)
    is JanitorOutcome.Success -> {
      val card = fetched.value
      val avatarFile = card.avatar?.let { InMemoryPickedFile(it.fileName, it.bytes) }
      val result = characters.importCards(
        cards = listOf(CardJsonWithAvatar(card.name, card.cardJson, avatarFile)),
        alreadyInLibrary = alreadyInLibrary,
        listener = listener,
      ).single()
      JanitorImportOutcome.Completed(result, card.leftoverChatOnAccount)
    }
  }

  private suspend fun assembleFetchedCard(
    apiBase: Url,
    dto: JanitorCharacterDto,
    token: String,
  ): JanitorOutcome<JanitorFetchedCard> =
    resolveDefinition(probe, apiBase, dto, token).flatMap { (extracted, leftover) ->
      fetchLorebooks(http, apiBase, dto, token).withLeftover(leftover).flatMap { characterBook ->
        fetchFullAvatar(dto.avatar).withLeftover(leftover).map { avatar ->
          val cardJsonObject = buildCharacterCardJson(dto, extracted, characterBook)
          val name = resolveCharacterName(dto.name, dto.chatName).ifBlank { dto.id }
          JanitorFetchedCard(
            name = name,
            cardJson = cardJsonObject.toString().encodeToByteArray(),
            avatar = avatar,
            leftoverChatOnAccount = leftover,
          )
        }
      }
    }

  private suspend fun <T> withSession(
    block: suspend (Url, String) -> JanitorOutcome<T>,
  ): JanitorOutcome<T> = withOptionalSession { apiBase, token ->
    if (token == null) JanitorOutcome.Failed(JanitorFailure.NeedsSignIn) else block(apiBase, token)
  }

  private suspend fun <T> withOptionalSession(
    block: suspend (Url, String?) -> JanitorOutcome<T>,
  ): JanitorOutcome<T> {
    val apiBase = (hosts.apiBaseUrl() as? ResolvedBaseUrl.Allowed)?.url
      ?: return JanitorOutcome.Failed(JanitorFailure.DisallowedHost)
    return when (val lookup = sessions.current()) {
      JanitorSessionLookup.SignedOut -> block(apiBase, null)
      JanitorSessionLookup.KeysLocked -> JanitorOutcome.Failed(JanitorFailure.KeysLocked)
      JanitorSessionLookup.KeysUnavailable -> JanitorOutcome.Failed(JanitorFailure.KeysUnavailable)
      is JanitorSessionLookup.SignedIn ->
        if (lookup.session.expiresAt <= clock.nowEpochSeconds()) {
          JanitorOutcome.Failed(JanitorFailure.NeedsSignIn)
        } else {
          block(apiBase, lookup.session.accessToken)
        }
    }
  }

  private suspend fun fetchFullAvatar(rawAvatar: String?): JanitorOutcome<JanitorAvatar?> {
    val fileName = sanitizeAvatarFileName(rawAvatar)
    val urlString = fileName?.let { hosts.buildAvatarUrl(it, width = null) }
    return if (fileName == null || urlString == null) {
      JanitorOutcome.Success(null)
    } else {
      when (val resp = http.bytes(Url(urlString))) {
        is JanitorHttpBytes.Ok -> JanitorOutcome.Success(JanitorAvatar(fileName, resp.bytes))
        JanitorHttpBytes.NotImage -> JanitorOutcome.Success(null)
        is JanitorHttpBytes.Failed ->
          if (resp.failure is JanitorFailure.Offline || resp.failure is JanitorFailure.DisallowedHost) {
            JanitorOutcome.Failed(resp.failure)
          } else {
            JanitorOutcome.Success(null)
          }
      }
    }
  }
}

private suspend fun resolveDefinition(
  probe: JanitorHiddenDefinitionProbe,
  apiBase: Url,
  dto: JanitorCharacterDto,
  token: String,
): JanitorOutcome<Pair<ExtractedDefinition?, Boolean>> = if (hasPublicDefinition(dto)) {
  JanitorOutcome.Success(null to false)
} else {
  probe.extract(apiBase, dto, token).map { it.definition to it.leftoverChatOnAccount }
}

private suspend fun fetchLorebooks(
  http: JanitorHttp,
  apiBase: Url,
  character: JanitorCharacterDto,
  token: String,
): JanitorOutcome<JsonObject?> {
  val publicLorebooks = character.scripts.orEmpty().filter { it.type == "lorebook" && it.isPublic }
  val verified = mutableListOf<JanitorScriptPayloadDto>()
  for (meta in publicLorebooks) {
    val url = apiUrl(apiBase, "hampter", "script", meta.id)
    when (val outcome = http.getJson(url, token, JanitorScriptPayloadDto.serializer())) {
      is JanitorOutcome.Failed -> return outcome
      is JanitorOutcome.Success -> if (isVerifiedPublicLorebook(outcome.value, meta.id)) {
        verified.add(outcome.value)
      }
    }
  }
  val characterName = resolveCharacterName(character.name, character.chatName)
  return JanitorOutcome.Success(mergeJanitorLorebooks(verified, characterName))
}

internal fun UpdatedAtClock.nowEpochSeconds(): Long = now() / MILLIS_PER_SECOND

private data class ListQuerySpec(val sort: String, val followingOnly: Boolean = false)

private fun JanitorList.querySpec(): ListQuerySpec = when (this) {
  JanitorList.Trending24h -> ListQuerySpec("trending24")
  JanitorList.TrendingWeek -> ListQuerySpec("trending")
  JanitorList.Popular -> ListQuerySpec("popular")
  JanitorList.ExploreAll -> ListQuerySpec("latest")
  JanitorList.Following -> ListQuerySpec("latest", followingOnly = true)
}

internal inline fun <A, B> JanitorOutcome<A>.map(transform: (A) -> B): JanitorOutcome<B> = when (this) {
  is JanitorOutcome.Success -> JanitorOutcome.Success(transform(value))
  is JanitorOutcome.Failed -> this
}

internal inline fun <A, B> JanitorOutcome<A>.flatMap(transform: (A) -> JanitorOutcome<B>): JanitorOutcome<B> =
  when (this) {
    is JanitorOutcome.Success -> transform(value)
    is JanitorOutcome.Failed -> this
  }

internal fun <T> JanitorOutcome<T>.withLeftover(leftover: Boolean): JanitorOutcome<T> = when (this) {
  is JanitorOutcome.Success -> this
  is JanitorOutcome.Failed -> JanitorOutcome.Failed(failure, leftover || leftoverChatOnAccount)
}

private fun isVerifiedPublicLorebook(payload: JanitorScriptPayloadDto, expectedId: String): Boolean {
  val isLorebook = payload.id == expectedId && payload.type == "lorebook"
  return isLorebook && payload.isPublic && payload.isCodePublic
}

private fun hasPublicDefinition(dto: JanitorCharacterDto): Boolean {
  if (!dto.showdefinition) return false
  return dto.personality != null ||
    dto.scenario != null ||
    dto.firstMessage != null ||
    dto.exampleDialogs != null
}

private fun buildCharactersUrl(
  apiBase: Url,
  page: Int,
  sort: String,
  query: String?,
  followingOnly: Boolean = false,
): Url = URLBuilder(apiBase).apply {
  appendPathSegments("hampter", "characters")
  parameters.append("page", page.toString())
  parameters.append("mode", "all")
  parameters.append("sort", sort)
  if (followingOnly) parameters.append("following", "true")
  if (query != null) parameters.append("search", query)
}.build()
