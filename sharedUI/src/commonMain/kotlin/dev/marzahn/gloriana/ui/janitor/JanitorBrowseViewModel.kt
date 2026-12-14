package dev.marzahn.gloriana.ui.janitor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.connection.KeysUnlock
import dev.marzahn.gloriana.logic.janitor.JanitorClient
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorList
import dev.marzahn.gloriana.logic.janitor.JanitorOutcome
import dev.marzahn.gloriana.logic.janitor.JanitorPage
import dev.marzahn.gloriana.logic.janitor.JanitorResult
import dev.marzahn.gloriana.logic.janitor.JanitorSessionLookup
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionCoordinator
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.VaultState
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.UnlockFlow
import dev.marzahn.gloriana.ui.connections.UnlockPrompt
import dev.marzahn.gloriana.ui.connections.UnlockPromptSlot
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.janitor_signed_in_snack
import dev.marzahn.gloriana.ui.resources.janitor_signed_out_snack
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

sealed interface JanitorBrowseIntent {
  sealed interface Feed : JanitorBrowseIntent

  sealed interface Overlay : JanitorBrowseIntent

  data class ScreenVisible(val visible: Boolean) : Overlay

  data class SelectList(val list: JanitorList) : Feed

  data class QueryChanged(val query: String) : Feed

  data object SubmitSearch : Feed

  data object ClearSearch : Feed

  data object Retry : Feed

  data object LoadNextPage : Feed

  data class OpenPreview(val result: JanitorResult) : Overlay

  data object ClosePreview : Overlay

  data object ImportPreview : Overlay

  data class ConsumeNotice(val id: Uuid) : Overlay

  data class AnswerDuplicate(val answer: AlreadyInLibraryAnswer) : Overlay

  data object SignOut : Overlay

  data class Passphrase(val intent: PassphraseIntent) : Overlay
}

class JanitorBrowseViewModel(
  private val client: JanitorClient,
  private val imports: JanitorImports,
  private val vault: KeyVault,
  private val keys: KeysUnlock,
  private val coordinator: JanitorSessionCoordinator,
) : ViewModel() {
  private val mutableUi = MutableStateFlow(JanitorBrowseState())
  private var feedJob: Job? = null
  private var previewJob: Job? = null
  private var searchEpoch = 0
  private var afterUnlock: (() -> Unit)? = null
  private val unlockFlow = UnlockFlow(
    vault = vault,
    holding = keys::holding,
    scope = viewModelScope,
    slot = object : UnlockPromptSlot {
      override val prompt: UnlockPrompt? get() = mutableUi.value.unlockPrompt
      override fun show(prompt: UnlockPrompt?) {
        mutableUi.update { it.copy(unlockPrompt = prompt) }
      }
    },
  )

  val state: StateFlow<JanitorBrowseState> = combine(
    mutableUi,
    imports.state,
    imports.anyImportRunning,
    vault.state,
  ) { ui, importState, anyRunning, vaultState ->
    ui.copy(
      importState = importState,
      anyImportRunning = anyRunning,
      keysUnreadable = vaultState.isUnreadable(),
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JanitorBrowseState())

  init {
    val initialSignInVersion = coordinator.signInVersion.value
    refreshSessionAndLoad()
    viewModelScope.launch {
      coordinator.signInVersion
        .dropWhile { it == initialSignInVersion }
        .collect {
          imports.clearFailure()
          imports.announce(AppMessage(getString(Res.string.janitor_signed_in_snack)))
          refreshSessionAndLoad()
          mutableUi.value.preview?.summary?.let(::openPreview)
        }
    }
    viewModelScope.launch {
      imports.state.collect { importState ->
        importState.reopenPreviewCard?.let { card ->
          imports.consumeReopenPreview()
          openPreview(card)
        }
        importState.failure?.let { failed ->
          when (failed.error) {
            JanitorImportError.KeysLocked -> {
              imports.clearFailure(failed.card.id)
              openUnlock { imports.start(failed.card) }
            }
            JanitorImportError.NeedsSignIn -> {
              if (mutableUi.value.auth == JanitorAuthStatus.SignedIn) {
                handleSessionEnded(signOutCoordinator = false)
              }
            }
            else -> Unit
          }
        }
      }
    }
  }

  fun on(intent: JanitorBrowseIntent) {
    when (intent) {
      is JanitorBrowseIntent.Feed -> handleFeed(intent)
      is JanitorBrowseIntent.Overlay -> handleOverlay(intent)
    }
  }

  private fun handleFeed(intent: JanitorBrowseIntent.Feed) {
    when (intent) {
      is JanitorBrowseIntent.SelectList -> {
        val current = mutableUi.value
        val allowed = intent.list != JanitorList.Following || current.signedIn
        val changed = current.activeQuery != null || current.selectedList != intent.list
        if (allowed && changed) {
          mutableUi.update { it.copy(selectedList = intent.list, activeQuery = null) }
          loadFirstPage()
        }
      }
      is JanitorBrowseIntent.QueryChanged -> mutableUi.update { it.copy(queryInput = intent.query) }
      JanitorBrowseIntent.SubmitSearch -> {
        val current = mutableUi.value
        if (current.signedIn) {
          val trimmed = current.queryInput.trim()
          if (trimmed.isEmpty()) {
            handleFeed(JanitorBrowseIntent.ClearSearch)
          } else {
            mutableUi.update { it.copy(activeQuery = trimmed) }
            loadFirstPage()
          }
        }
      }
      JanitorBrowseIntent.ClearSearch -> {
        val hadQuery = mutableUi.value.activeQuery != null
        mutableUi.update { it.copy(queryInput = "", activeQuery = null) }
        if (hadQuery) loadFirstPage()
      }
      JanitorBrowseIntent.Retry -> loadFirstPage()
      JanitorBrowseIntent.LoadNextPage -> loadNextPage()
    }
  }

  private fun handleOverlay(intent: JanitorBrowseIntent.Overlay) {
    when (intent) {
      is JanitorBrowseIntent.ScreenVisible -> imports.setBrowseVisible(intent.visible)
      is JanitorBrowseIntent.OpenPreview -> openPreview(intent.result)
      JanitorBrowseIntent.ClosePreview -> {
        previewJob?.cancel()
        imports.setOpenPreview(null)
        mutableUi.update { it.copy(preview = null) }
      }
      JanitorBrowseIntent.ImportPreview -> mutableUi.value.preview?.summary?.let { imports.start(it) }
      is JanitorBrowseIntent.ConsumeNotice -> imports.consumeNotice(intent.id)
      is JanitorBrowseIntent.AnswerDuplicate -> imports.answer(intent.answer)
      JanitorBrowseIntent.SignOut -> viewModelScope.launch {
        coordinator.signOut()
        imports.clearFailure()
        mutableUi.update { current ->
          current.copy(
            auth = JanitorAuthStatus.SignedOut,
            selectedList = fallbackListIfSignedOut(signedIn = false, current.selectedList),
            queryInput = "",
            activeQuery = null,
          )
        }
        imports.announce(AppMessage(getString(Res.string.janitor_signed_out_snack)))
        loadFirstPage()
      }
      is JanitorBrowseIntent.Passphrase -> {
        if (intent.intent == PassphraseIntent.Cancel) afterUnlock = null
        unlockFlow.on(intent.intent) {
          val action = afterUnlock
          afterUnlock = null
          action?.invoke()
        }
      }
    }
  }

  suspend fun fetchAvatar(url: String): ByteArray? = client.fetchAvatar(url)

  private fun refreshSessionAndLoad() {
    viewModelScope.launch {
      val lookup = client.sessionState()
      val signedIn = lookup is JanitorSessionLookup.SignedIn ||
        lookup == JanitorSessionLookup.KeysLocked ||
        lookup == JanitorSessionLookup.KeysUnavailable
      mutableUi.update { current ->
        current.copy(
          auth = if (signedIn) JanitorAuthStatus.SignedIn else JanitorAuthStatus.SignedOut,
          selectedList = fallbackListIfSignedOut(signedIn, current.selectedList),
          activeQuery = if (signedIn) current.activeQuery else null,
        )
      }
      loadFirstPage()
    }
  }

  private fun loadFirstPage() {
    feedJob?.cancel()
    mutableUi.update { it.copy(feed = JanitorFeedState.Loading) }
    val snapshot = mutableUi.value
    feedJob = viewModelScope.launch {
      val outcome = fetchPage(client, snapshot.selectedList, snapshot.activeQuery, page = 1)
      when (outcome) {
        is JanitorOutcome.Success -> {
          val page = outcome.value
          val announcement = if (snapshot.activeQuery != null) ++searchEpoch else null
          mutableUi.update { it.copy(feed = page.toLoadedFeed(announcement)) }
        }
        is JanitorOutcome.Failed -> handleFailure(outcome.failure, isMore = false)
      }
    }
  }

  private fun loadNextPage() {
    val current = mutableUi.value
    val loaded = current.feed as? JanitorFeedState.Loaded ?: return
    if (!loaded.hasMore || loaded.loadingMore || !current.signedIn) return
    val nextPage = loaded.page + 1
    mutableUi.update { it.copy(feed = loaded.copy(loadingMore = true, moreError = null)) }
    feedJob?.cancel()
    feedJob = viewModelScope.launch {
      val outcome = fetchPage(client, current.selectedList, current.activeQuery, nextPage)
      when (outcome) {
        is JanitorOutcome.Success -> mutableUi.update { state ->
          val existing = state.feed as? JanitorFeedState.Loaded ?: return@update state
          state.copy(feed = existing.appending(outcome.value))
        }
        is JanitorOutcome.Failed -> handleFailure(outcome.failure, isMore = true)
      }
    }
  }

  private fun openPreview(result: JanitorResult) {
    imports.setOpenPreview(result.id)
    mutableUi.update { it.copy(preview = JanitorPreviewDialogState(summary = result, loadingDetails = true)) }
    previewJob?.cancel()
    previewJob = viewModelScope.launch {
      val outcome = client.fetchPreview(result.id)
      mutableUi.update { current ->
        val preview = current.preview?.takeIf { it.summary.id == result.id } ?: return@update current
        val next = when (outcome) {
          is JanitorOutcome.Success -> preview.copy(details = outcome.value, loadingDetails = false)
          is JanitorOutcome.Failed -> preview.copy(loadingDetails = false)
        }
        current.copy(preview = next)
      }
    }
  }

  private suspend fun handleSessionEnded(signOutCoordinator: Boolean) {
    if (signOutCoordinator) coordinator.signOut()
    val reload = mutableUi.value.selectedList == JanitorList.Following ||
      mutableUi.value.activeQuery != null ||
      mutableUi.value.feed is JanitorFeedState.Loading
    mutableUi.update { current ->
      current.copy(
        auth = JanitorAuthStatus.SessionEnded,
        selectedList = fallbackListIfSignedOut(signedIn = false, current.selectedList),
        activeQuery = null,
        feed = (current.feed as? JanitorFeedState.Loaded)?.copy(loadingMore = false, moreError = null)
          ?: current.feed,
      )
    }
    if (reload) loadFirstPage()
  }

  private suspend fun handleFailure(failure: JanitorFailure, isMore: Boolean) {
    when (failure) {
      JanitorFailure.NeedsSignIn -> handleSessionEnded(signOutCoordinator = true)
      JanitorFailure.KeysLocked -> {
        if (isMore) {
          mutableUi.update { current ->
            val loaded = current.feed as? JanitorFeedState.Loaded ?: return@update current
            current.copy(feed = loaded.copy(loadingMore = false, moreError = null))
          }
        }
        openUnlock { if (isMore) loadNextPage() else loadFirstPage() }
      }
      JanitorFailure.KeysUnavailable -> {
        val error = if (vault.state.value.isUnreadable()) {
          JanitorPageError.KeysUnreadable
        } else {
          JanitorPageError.KeychainUnavailable
        }
        mutableUi.update { it.withPageError(error, isMore) }
      }
      else -> {
        val error = failure.toNetworkErrorOrNull() ?: JanitorNetworkError.Unreadable
        mutableUi.update { it.withPageError(error, isMore) }
      }
    }
  }

  private fun openUnlock(then: () -> Unit) {
    afterUnlock = then
    unlockFlow.open { prompt -> mutableUi.update { it.copy(unlockPrompt = prompt) } }
  }
}

private suspend fun fetchPage(
  client: JanitorClient,
  list: JanitorList,
  query: String?,
  page: Int,
): JanitorOutcome<JanitorPage> = if (query != null) client.search(query, page) else client.list(list, page)

private fun fallbackListIfSignedOut(signedIn: Boolean, current: JanitorList): JanitorList =
  if (!signedIn && current == JanitorList.Following) JanitorList.Trending24h else current

private fun VaultState.isUnreadable(): Boolean = needsStartingOver || this == VaultState.PassphraseDamaged

private fun JanitorPage.toLoadedFeed(announcement: Int?): JanitorFeedState.Loaded = JanitorFeedState.Loaded(
  items = items,
  page = page,
  hasMore = hasMore,
  reachedPaginationLimit = reachedPaginationLimit,
  searchAnnouncement = announcement,
)

private fun JanitorBrowseState.withPageError(mapped: JanitorPageError, isMore: Boolean): JanitorBrowseState =
  if (isMore) {
    val loaded = feed as? JanitorFeedState.Loaded ?: return this
    copy(feed = loaded.copy(loadingMore = false, moreError = mapped))
  } else {
    copy(feed = JanitorFeedState.Failed(mapped))
  }

private fun JanitorFeedState.Loaded.appending(page: JanitorPage): JanitorFeedState.Loaded {
  val existingIds = items.mapTo(HashSet()) { it.id }
  val added = page.items.filterNot { it.id in existingIds }
  return copy(
    items = items + added,
    page = page.page,
    hasMore = page.hasMore,
    reachedPaginationLimit = page.reachedPaginationLimit,
    loadingMore = false,
    moreError = null,
  )
}
