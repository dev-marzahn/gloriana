package dev.marzahn.gloriana.logic.janitor.signin

import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorHosts
import dev.marzahn.gloriana.logic.janitor.ResolvedBaseUrl
import dev.marzahn.gloriana.logic.keys.KeyFileResult

sealed interface JanitorSignInOutcome {
  data object SignedIn : JanitorSignInOutcome

  data object Cancelled : JanitorSignInOutcome

  data object NeedsPassphrase : JanitorSignInOutcome

  data object KeysLocked : JanitorSignInOutcome

  data object KeychainUnavailable : JanitorSignInOutcome

  data object KeysUnreadable : JanitorSignInOutcome

  data object KeepFailed : JanitorSignInOutcome

  data class Failed(val failure: JanitorFailure) : JanitorSignInOutcome
}

class JanitorSessionCoordinator(
  private val webStorage: JanitorWebStorage,
  private val store: JanitorSessionStore,
  switches: DebugSwitches = DebugSwitches.None,
) {
  private val hosts = JanitorHosts(switches)

  fun apiBaseUrl(): String? = (hosts.apiBaseUrl() as? ResolvedBaseUrl.Allowed)?.url?.toString()?.trimEnd('/')

  fun loginUrl(): String? = apiBaseUrl()?.let { "$it/login" }

  suspend fun isSignedIn(): Boolean = store.hasStoredSession()

  suspend fun completeSignIn(result: JanitorSignInResult): JanitorSignInOutcome = when (result) {
    JanitorSignInResult.Cancelled -> {
      webStorage.clear()
      JanitorSignInOutcome.Cancelled
    }
    is JanitorSignInResult.Failed -> {
      webStorage.clear()
      JanitorSignInOutcome.Failed(result.failure)
    }
    is JanitorSignInResult.SignedIn -> {
      val outcome = when (store.save(result.session)) {
        JanitorSessionSaveResult.Saved -> JanitorSignInOutcome.SignedIn
        JanitorSessionSaveResult.NeedsPassphrase -> JanitorSignInOutcome.NeedsPassphrase
        JanitorSessionSaveResult.KeysLocked -> JanitorSignInOutcome.KeysLocked
        JanitorSessionSaveResult.KeychainUnavailable -> JanitorSignInOutcome.KeychainUnavailable
        JanitorSessionSaveResult.KeysUnreadable -> JanitorSignInOutcome.KeysUnreadable
        JanitorSessionSaveResult.WriteFailed -> JanitorSignInOutcome.KeepFailed
      }
      webStorage.clear()
      outcome
    }
  }

  suspend fun signOut(): KeyFileResult {
    val result = store.clear()
    webStorage.clear()
    return result
  }
}
