package dev.marzahn.gloriana.logic.janitor.signin

import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement

data class JanitorSignInRetryPolicy(
  val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
  val retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS,
) {
  init {
    require(maxAttempts >= 1) { "maxAttempts must be at least 1" }
    require(retryDelayMs >= 0L) { "retryDelayMs must be non-negative" }
  }

  companion object {
    const val DEFAULT_MAX_ATTEMPTS: Int = 12
    const val DEFAULT_RETRY_DELAY_MS: Long = 250L
    const val DEFAULT_HANDOFF_TIMEOUT_MS: Long = DEFAULT_MAX_ATTEMPTS * DEFAULT_RETRY_DELAY_MS
  }
}

@OptIn(ExperimentalAtomicApi::class)
class JanitorSignInSessionTracker(
  private val apiBaseUrl: String,
  readCookieSession: () -> JanitorSession?,
  private val readScriptSession: ((JanitorSession?) -> Unit) -> Unit,
  private val scheduleRetry: (delayMs: Long, action: () -> Unit) -> Unit,
  private val onTerminal: (JanitorSignInResult) -> Unit,
  private val retryPolicy: JanitorSignInRetryPolicy = JanitorSignInRetryPolicy(),
) {
  private sealed interface State {
    data object Idle : State
    data class Probing(val generation: Int) : State
    data object Done : State
  }

  private val cookieSession = RetriedRead(readCookieSession)
  private val state = AtomicReference<State>(State.Idle)
  private val nextGeneration = AtomicInt(1)

  fun onUrlChanged(url: String?) {
    if (!isReadyForSettledProbe(url)) return
    startProbeIfIdle()
  }

  fun onPageLoaded(url: String?) {
    if (!isReadyForSettledProbe(url)) return
    when (val current = state.load()) {
      State.Done -> Unit
      State.Idle -> startProbeIfIdle()
      is State.Probing -> readSession(current, onMiss = {})
    }
  }

  fun onNavigationLeftApp() {
    emit(JanitorSignInResult.Failed(JanitorFailure.Unreadable))
  }

  fun onMainFrameLoadError(isAborted: Boolean = false) {
    if (!isAborted) {
      emit(JanitorSignInResult.Failed(JanitorFailure.Offline))
    }
  }

  fun onRenderProcessGone() {
    emit(JanitorSignInResult.Failed(JanitorFailure.Offline))
  }

  fun onClosed() {
    emit(JanitorSignInResult.Cancelled)
  }

  fun dispose() {
    state.store(State.Done)
  }

  private fun isReadyForSettledProbe(url: String?): Boolean {
    if (url == null || state.load() == State.Done) return false
    val fromFragment = JanitorSupabaseSessionParser.parseFromUrlFragment(url, apiBaseUrl)
    return when {
      fromFragment != null -> {
        emit(JanitorSignInResult.SignedIn(fromFragment))
        false
      }
      !JanitorSupabaseSessionParser.isSettledSignedInUrl(url, apiBaseUrl) -> {
        while (true) {
          val current = state.load()
          if (current !is State.Probing || state.compareAndSet(current, State.Idle)) break
        }
        false
      }
      else -> true
    }
  }

  private fun startProbeIfIdle() {
    val probing = State.Probing(nextGeneration.fetchAndIncrement())
    if (state.compareAndSet(State.Idle, probing)) {
      fun attempt(number: Int) {
        readSession(probing) {
          if (number < retryPolicy.maxAttempts) {
            scheduleRetry(retryPolicy.retryDelayMs) { attempt(number + 1) }
          } else {
            emit(JanitorSignInResult.Failed(JanitorFailure.Unreadable), expected = probing)
          }
        }
      }
      attempt(1)
    }
  }

  private fun readSession(probing: State.Probing, onMiss: () -> Unit) {
    if (state.load() != probing) return
    val fromCookies = cookieSession.orNull()
    if (fromCookies != null) {
      emit(JanitorSignInResult.SignedIn(fromCookies), expected = probing)
      return
    }
    readScriptSession { fromScript ->
      if (state.load() != probing) return@readScriptSession
      if (fromScript != null) {
        emit(JanitorSignInResult.SignedIn(fromScript), expected = probing)
      } else {
        onMiss()
      }
    }
  }

  private fun emit(result: JanitorSignInResult, expected: State.Probing? = null) {
    val transitioned = if (expected != null) {
      state.compareAndSet(expected, State.Done)
    } else {
      state.exchange(State.Done) != State.Done
    }
    if (transitioned) {
      onTerminal(result)
    }
  }
}
