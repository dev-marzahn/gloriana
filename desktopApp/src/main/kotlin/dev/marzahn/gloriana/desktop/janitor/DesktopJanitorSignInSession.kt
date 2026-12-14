package dev.marzahn.gloriana.desktop.janitor

import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInRetryPolicy
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInSessionTracker
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSupabaseSessionParser

internal class DesktopJanitorSignInSession(
  apiBaseUrl: String,
  readCookies: (String) -> Map<String, String>,
  evaluateScript: (String) -> String?,
  scheduleRetry: (delayMs: Long, action: () -> Unit) -> Unit,
  onTerminal: (JanitorSignInResult) -> Unit,
  retryPolicy: JanitorSignInRetryPolicy = JanitorSignInRetryPolicy(),
) {
  private val tracker = JanitorSignInSessionTracker(
    apiBaseUrl = apiBaseUrl,
    readCookieSession = {
      readCookies(apiBaseUrl).let(JanitorSupabaseSessionParser::parseFromCookies)
    },
    readScriptSession = { deliver ->
      val parsed = runCatching { evaluateScript(JanitorSupabaseSessionParser.SessionReadScript) }
        .getOrNull()
        ?.let(JanitorSupabaseSessionParser::parseFromScriptResult)
      deliver(parsed)
    },
    scheduleRetry = scheduleRetry,
    onTerminal = onTerminal,
    retryPolicy = retryPolicy,
  )

  fun onMainFrameNavigated(url: String?) {
    tracker.onUrlChanged(url)
  }

  fun onMainFrameLoadEnd(url: String?) {
    tracker.onPageLoaded(url)
  }

  fun onMainFrameLoadError(isAborted: Boolean) {
    tracker.onMainFrameLoadError(isAborted)
  }

  fun onWindowClosed() {
    tracker.onClosed()
  }

  fun dispose() {
    tracker.dispose()
  }
}
