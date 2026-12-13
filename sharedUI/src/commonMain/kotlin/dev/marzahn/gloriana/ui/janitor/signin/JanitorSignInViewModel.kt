package dev.marzahn.gloriana.ui.janitor.signin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.connection.KeysUnlock
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionCoordinator
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInOutcome
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.KeysOpening
import dev.marzahn.gloriana.logic.keys.VaultState
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.UnlockFlow
import dev.marzahn.gloriana.ui.connections.UnlockPrompt
import dev.marzahn.gloriana.ui.connections.UnlockPromptSlot
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class JanitorSignInPhase {
  WebView,
  LoadFailed,
  KeepFailed,
  KeychainUnavailable,
  KeysUnreadable,
  SignedIn,
}

data class JanitorSignInState(
  val loginUrl: String?,
  val apiBaseUrl: String?,
  val attempt: Int = 0,
  val phase: JanitorSignInPhase = JanitorSignInPhase.WebView,
  val unlockPrompt: UnlockPrompt? = null,
  val needsPassphrase: Boolean = false,
)

class JanitorSignInViewModel(
  private val coordinator: JanitorSessionCoordinator,
  private val vault: KeyVault,
  private val keys: KeysUnlock,
  private val appScope: ApplicationScope,
) : ViewModel() {
  private val mutableState = MutableStateFlow(
    JanitorSignInState(
      loginUrl = coordinator.loginUrl(),
      apiBaseUrl = coordinator.apiBaseUrl(),
      phase = if (coordinator.loginUrl() != null) {
        JanitorSignInPhase.WebView
      } else {
        JanitorSignInPhase.LoadFailed
      },
    ),
  )

  private var pendingSession: JanitorSession? = null
  private var activeSaveJob: Job? = null

  private val unlockFlow = UnlockFlow(
    vault = vault,
    holding = keys::holding,
    scope = viewModelScope,
    slot = object : UnlockPromptSlot {
      override val prompt: UnlockPrompt? get() = mutableState.value.unlockPrompt

      override fun show(prompt: UnlockPrompt?) {
        mutableState.update { it.copy(unlockPrompt = prompt) }
      }
    },
  )

  val state: StateFlow<JanitorSignInState> = mutableState.asStateFlow()

  init {
    coordinator.beginSignIn()
    viewModelScope.launch {
      when (vault.prepare(KeysOpening.IfPassphraseProtected)) {
        VaultState.Locked, VaultState.PassphraseDamaged -> unlockFlow.open { prompt ->
          mutableState.update { it.copy(unlockPrompt = prompt) }
        }
        VaultState.NoKeychain -> mutableState.update { it.copy(needsPassphrase = true) }
        else -> Unit
      }
    }
  }

  override fun onCleared() {
    coordinator.endSignIn()
    val saving = activeSaveJob?.isActive == true
    if (!saving && mutableState.value.phase != JanitorSignInPhase.SignedIn) {
      appScope.launch { coordinator.completeSignIn(JanitorSignInResult.Cancelled) }
    }
  }

  fun onWebViewResult(result: JanitorSignInResult) {
    if (mutableState.value.phase == JanitorSignInPhase.SignedIn || activeSaveJob?.isActive == true) return
    when (result) {
      is JanitorSignInResult.SignedIn -> saveSession(result.session)
      else -> viewModelScope.launch { applyOutcome(coordinator.completeSignIn(result)) }
    }
  }

  fun onRetry() {
    pendingSession = null
    mutableState.update { current ->
      current.copy(
        attempt = current.attempt + 1,
        phase = if (current.loginUrl != null) JanitorSignInPhase.WebView else JanitorSignInPhase.LoadFailed,
      )
    }
  }

  fun onUnlockIntent(intent: PassphraseIntent) {
    val dismissingPending = intent == PassphraseIntent.Cancel &&
      mutableState.value.unlockPrompt?.busy == false &&
      pendingSession != null
    unlockFlow.on(intent) {
      val pending = pendingSession
      if (pending != null) {
        pendingSession = null
        saveSession(pending)
      }
    }
    if (dismissingPending) {
      pendingSession = null
      mutableState.update { it.copy(phase = JanitorSignInPhase.KeepFailed) }
    }
  }

  fun onPassphraseHandled() {
    mutableState.update { it.copy(needsPassphrase = false) }
  }

  private fun saveSession(session: JanitorSession) {
    pendingSession = session
    val saveJob = appScope.launch {
      val outcome = coordinator.completeSignIn(JanitorSignInResult.SignedIn(session))
      viewModelScope.launch { applyOutcome(outcome) }
    }
    activeSaveJob = saveJob
    saveJob.invokeOnCompletion {
      if (activeSaveJob === saveJob) activeSaveJob = null
    }
  }

  private fun applyOutcome(outcome: JanitorSignInOutcome) {
    when (outcome) {
      JanitorSignInOutcome.SignedIn -> {
        pendingSession = null
        mutableState.update { it.copy(phase = JanitorSignInPhase.SignedIn, unlockPrompt = null) }
      }
      JanitorSignInOutcome.Cancelled -> Unit
      JanitorSignInOutcome.NeedsPassphrase -> {
        pendingSession = null
        mutableState.update { it.copy(needsPassphrase = true) }
      }
      JanitorSignInOutcome.KeysLocked -> unlockFlow.open { prompt ->
        mutableState.update { it.copy(unlockPrompt = prompt) }
      }
      JanitorSignInOutcome.KeychainUnavailable -> {
        pendingSession = null
        mutableState.update { it.copy(phase = JanitorSignInPhase.KeychainUnavailable) }
      }
      JanitorSignInOutcome.KeysUnreadable -> {
        pendingSession = null
        mutableState.update { it.copy(phase = JanitorSignInPhase.KeysUnreadable) }
      }
      JanitorSignInOutcome.KeepFailed -> {
        pendingSession = null
        mutableState.update { it.copy(phase = JanitorSignInPhase.KeepFailed) }
      }
      is JanitorSignInOutcome.Failed -> {
        pendingSession = null
        val phase = when (outcome.failure) {
          JanitorFailure.Offline -> JanitorSignInPhase.LoadFailed
          else -> JanitorSignInPhase.KeepFailed
        }
        mutableState.update { it.copy(phase = phase) }
      }
    }
  }
}
