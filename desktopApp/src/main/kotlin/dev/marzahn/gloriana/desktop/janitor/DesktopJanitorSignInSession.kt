package dev.marzahn.gloriana.desktop.janitor

import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSupabaseSessionParser
import java.util.concurrent.atomic.AtomicBoolean

internal class DesktopJanitorSignInSession(
  private val apiBaseUrl: String,
  private val readCookies: (String) -> Map<String, String>,
  private val evaluateScript: (String) -> String?,
  private val onTerminal: (JanitorSignInResult) -> Unit,
) {
  private val emitted = AtomicBoolean(false)

  fun onMainFrameNavigated(url: String?) {
    tryReadSettledSession(url, failIfUnreadable = false)
  }

  fun onMainFrameLoadEnd(url: String?) {
    tryReadSettledSession(url, failIfUnreadable = true)
  }

  private fun tryReadSettledSession(url: String?, failIfUnreadable: Boolean) {
    val settled = url != null &&
      !emitted.get() &&
      JanitorSupabaseSessionParser.isSettledSignedInUrl(url, apiBaseUrl)
    if (!settled) return

    val fromCookies = runCatching { readCookies(apiBaseUrl) }
      .getOrNull()
      ?.let(JanitorSupabaseSessionParser::parseFromCookies)
    if (fromCookies != null) {
      emit(JanitorSignInResult.SignedIn(fromCookies))
      return
    }

    val fromScript = runCatching { evaluateScript(JanitorSupabaseSessionParser.SessionReadScript) }
      .getOrNull()
      ?.let(JanitorSupabaseSessionParser::parseFromScriptResult)
    if (fromScript != null) {
      emit(JanitorSignInResult.SignedIn(fromScript))
    } else if (failIfUnreadable) {
      emit(JanitorSignInResult.Failed(JanitorFailure.Unreadable))
    }
  }

  fun onMainFrameLoadError(isAborted: Boolean) {
    if (!isAborted) {
      emit(JanitorSignInResult.Failed(JanitorFailure.Offline))
    }
  }

  fun onWindowClosed() {
    emit(JanitorSignInResult.Cancelled)
  }

  private fun emit(result: JanitorSignInResult) {
    if (emitted.compareAndSet(false, true)) {
      onTerminal(result)
    }
  }
}
