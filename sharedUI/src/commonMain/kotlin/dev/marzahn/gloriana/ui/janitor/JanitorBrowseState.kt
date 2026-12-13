package dev.marzahn.gloriana.ui.janitor

import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorList
import dev.marzahn.gloriana.logic.janitor.JanitorPreview
import dev.marzahn.gloriana.logic.janitor.JanitorResult
import dev.marzahn.gloriana.ui.connections.UnlockPrompt

enum class JanitorAuthStatus {
  SignedOut,
  SignedIn,
  SessionEnded,
}

sealed interface JanitorNetworkError : JanitorPageError, JanitorImportError {
  data object Offline : JanitorNetworkError

  data class HostError(val status: Int) : JanitorNetworkError

  data object Unreadable : JanitorNetworkError
}

sealed interface JanitorPageError {
  data object KeychainUnavailable : JanitorPageError

  data object KeysUnreadable : JanitorPageError
}

internal fun JanitorFailure.toNetworkErrorOrNull(): JanitorNetworkError? = when (this) {
  JanitorFailure.Offline -> JanitorNetworkError.Offline
  is JanitorFailure.HostError -> JanitorNetworkError.HostError(status)
  JanitorFailure.DisallowedHost, JanitorFailure.Unreadable, JanitorFailure.ProxyDisabled ->
    JanitorNetworkError.Unreadable
  JanitorFailure.NeedsSignIn, JanitorFailure.KeysLocked, JanitorFailure.KeysUnavailable -> null
}

sealed interface JanitorFeedState {
  data object Loading : JanitorFeedState

  data class Failed(val error: JanitorPageError) : JanitorFeedState

  data class Loaded(
    val items: List<JanitorResult>,
    val page: Int,
    val hasMore: Boolean,
    val reachedPaginationLimit: Boolean,
    val loadingMore: Boolean = false,
    val moreError: JanitorPageError? = null,
    val searchAnnouncement: Int? = null,
  ) : JanitorFeedState
}

data class JanitorPreviewDialogState(
  val summary: JanitorResult,
  val details: JanitorPreview? = null,
  val loadingDetails: Boolean = true,
)

data class JanitorBrowseState(
  val auth: JanitorAuthStatus = JanitorAuthStatus.SignedOut,
  val selectedList: JanitorList = JanitorList.Trending24h,
  val queryInput: String = "",
  val activeQuery: String? = null,
  val feed: JanitorFeedState = JanitorFeedState.Loading,
  val preview: JanitorPreviewDialogState? = null,
  val importState: JanitorImportState = JanitorImportState(),
  val anyImportRunning: Boolean = false,
  val keysUnreadable: Boolean = false,
  val unlockPrompt: UnlockPrompt? = null,
) {
  val signedIn: Boolean get() = auth == JanitorAuthStatus.SignedIn

  val visibleLists: List<JanitorList>
    get() = if (signedIn) {
      JanitorList.entries
    } else {
      JanitorList.entries.filterNot { it == JanitorList.Following }
    }
}
