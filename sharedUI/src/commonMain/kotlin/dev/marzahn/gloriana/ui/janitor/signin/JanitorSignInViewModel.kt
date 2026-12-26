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

private sealed interface SessionSave {
  data object Idle : SessionSave

  data object Saving : SessionSave

  class AwaitingUnlock(val session: JanitorSession) : SessionSave
}

class JanitorSignInViewModel(
  private val coordinator: JanitorSessionCoordinator,
  private val vault: KeyVault,
  keys: KeysUnlock,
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

  private var sessionSave: SessionSave = SessionSave.Idle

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
        VaultState.Locked, VaultState.PassphraseDamaged -> askToUnlock()
        VaultState.NoKeychain -> mutableState.update { it.copy(needsPassphrase = true) }
        else -> Unit
      }
    }
  }

  override fun onCleared() {
    coordinator.endSignIn()
    if (sessionSave != SessionSave.Saving && mutableState.value.phase != JanitorSignInPhase.SignedIn) {
      appScope.launch { coordinator.completeSignIn(JanitorSignInResult.Cancelled) }
    }
  }

  fun onWebViewResult(result: JanitorSignInResult) {
    if (mutableState.value.phase == JanitorSignInPhase.SignedIn || sessionSave == SessionSave.Saving) return
    when (result) {
      is JanitorSignInResult.SignedIn -> saveSession(result.session)
      else -> viewModelScope.launch { applyOutcome(coordinator.completeSignIn(result)) }
    }
  }

  fun onRetry() {
    if (sessionSave is SessionSave.AwaitingUnlock) sessionSave = SessionSave.Idle
    mutableState.update { current ->
      current.copy(
        attempt = current.attempt + 1,
        phase = if (current.loginUrl != null) JanitorSignInPhase.WebView else JanitorSignInPhase.LoadFailed,
      )
    }
  }

  fun onUnlockIntent(intent: PassphraseIntent) {
    unlockFlow.on(intent, onUnlocked = ::saveSessionAwaitingUnlock)
    val dismissed = intent == PassphraseIntent.Cancel && mutableState.value.unlockPrompt == null
    if (dismissed && sessionSave is SessionSave.AwaitingUnlock) {
      sessionSave = SessionSave.Idle
      mutableState.update { it.copy(phase = JanitorSignInPhase.KeepFailed) }
    }
  }

  fun onPassphraseHandled() {
    mutableState.update { it.copy(needsPassphrase = false) }
  }

  private fun saveSession(session: JanitorSession) {
    sessionSave = SessionSave.Saving
    appScope.launch {
      val outcome = coordinator.completeSignIn(JanitorSignInResult.SignedIn(session))
      viewModelScope.launch {
        sessionSave = when (outcome) {
          JanitorSignInOutcome.KeysLocked -> SessionSave.AwaitingUnlock(session)
          else -> SessionSave.Idle
        }
        applyOutcome(outcome)
      }
    }
  }

  private fun saveSessionAwaitingUnlock() {
    val awaiting = sessionSave as? SessionSave.AwaitingUnlock ?: return
    saveSession(awaiting.session)
  }

  private fun askToUnlock() {
    if (mutableState.value.unlockPrompt != null) return
    unlockFlow.open { prompt -> mutableState.update { it.copy(unlockPrompt = prompt) } }
  }

  private fun saveOrAskToUnlock() {
    if (vault.state.value == VaultState.PassphraseUnlocked) saveSessionAwaitingUnlock() else askToUnlock()
  }

  private fun applyOutcome(outcome: JanitorSignInOutcome) {
    when (outcome) {
      JanitorSignInOutcome.SignedIn ->
        mutableState.update { it.copy(phase = JanitorSignInPhase.SignedIn, unlockPrompt = null) }
      JanitorSignInOutcome.Cancelled -> Unit
      JanitorSignInOutcome.NeedsPassphrase -> mutableState.update { it.copy(needsPassphrase = true) }
      JanitorSignInOutcome.KeysLocked -> saveOrAskToUnlock()
      JanitorSignInOutcome.KeychainUnavailable ->
        mutableState.update { it.copy(phase = JanitorSignInPhase.KeychainUnavailable) }
      JanitorSignInOutcome.KeysUnreadable ->
        mutableState.update { it.copy(phase = JanitorSignInPhase.KeysUnreadable) }
      JanitorSignInOutcome.KeepFailed ->
        mutableState.update { it.copy(phase = JanitorSignInPhase.KeepFailed) }
      is JanitorSignInOutcome.Failed -> {
        val phase = when (outcome.failure) {
          JanitorFailure.Offline -> JanitorSignInPhase.LoadFailed
          else -> JanitorSignInPhase.KeepFailed
        }
        mutableState.update { it.copy(phase = phase) }
      }
    }
  }
}
