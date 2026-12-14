package dev.marzahn.gloriana.logic.janitor

import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.debug.DebugSetting

enum class JanitorList {
  Trending24h,
  TrendingWeek,
  Popular,
  ExploreAll,
  Following,
}

enum class JanitorDebugSetting(override val key: String) : DebugSetting {
  ApiBaseUrl("janitor.api.baseUrl"),
  AvatarBaseUrl("janitor.avatar.baseUrl"),
}

data class JanitorPage(
  val items: List<JanitorResult>,
  val page: Int,
  val hasMore: Boolean,
  val reachedPaginationLimit: Boolean,
)

data class JanitorResult(
  val id: String,
  val name: String,
  val creatorName: String,
  val creatorId: String,
  val description: String,
  val avatarUrl: String?,
  val tags: List<String>,
  val isNsfw: Boolean,
  val totalTokens: Int,
  val chatCount: Long,
  val messageCount: Long,
)

data class JanitorPreview(
  val id: String,
  val name: String,
  val creatorName: String,
  val creatorId: String,
  val description: String,
  val avatarUrl: String?,
  val tags: List<String>,
  val definitionHidden: Boolean,
  val allowProxy: Boolean,
  val hasPrivateLorebook: Boolean,
)

class JanitorAvatar(val fileName: String, val bytes: ByteArray)

class JanitorFetchedCard(
  val name: String,
  val cardJson: ByteArray,
  val avatar: JanitorAvatar?,
  val leftoverChatOnAccount: Boolean = false,
)

sealed interface JanitorFailure {
  data object Offline : JanitorFailure

  data object DisallowedHost : JanitorFailure

  data class HostError(val status: Int, val detail: String = "") : JanitorFailure

  data object Unreadable : JanitorFailure

  data object NeedsSignIn : JanitorFailure

  data object KeysLocked : JanitorFailure

  data object KeysUnavailable : JanitorFailure

  data object ProxyDisabled : JanitorFailure
}

sealed interface JanitorOutcome<out T> {
  data class Success<T>(val value: T) : JanitorOutcome<T>

  data class Failed(val failure: JanitorFailure, val leftoverChatOnAccount: Boolean = false) :
    JanitorOutcome<Nothing>
}

sealed interface JanitorImportOutcome {
  data class Completed(val result: FileImportResult, val leftoverChatOnAccount: Boolean = false) :
    JanitorImportOutcome

  data class Failed(val failure: JanitorFailure, val leftoverChatOnAccount: Boolean = false) :
    JanitorImportOutcome
}

data class JanitorSession(val accessToken: String, val expiresAt: Long)

sealed interface JanitorSessionLookup {
  data object SignedOut : JanitorSessionLookup

  data class SignedIn(val session: JanitorSession) : JanitorSessionLookup

  data object KeysLocked : JanitorSessionLookup

  data object KeysUnavailable : JanitorSessionLookup
}

fun interface JanitorSessionProvider {
  suspend fun current(): JanitorSessionLookup
}
