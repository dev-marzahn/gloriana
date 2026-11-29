package dev.marzahn.gloriana.android.tasks

import dev.marzahn.gloriana.ui.tasks.DrawnNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal interface Foreground {
  fun enter(notice: DrawnNotice): Boolean

  fun show(notice: DrawnNotice)

  fun leave()
}

private class Shown(val session: KeepAliveSession, val notice: DrawnNotice)

private val LatestSession?.held: KeepAliveSession? get() = (this as? LatestSession.Held)?.session

internal class TaskForeground(
  private val latestSession: StateFlow<LatestSession?>,
  private val foreground: Foreground,
  private val scope: CoroutineScope,
) {
  private var following: Job? = null
  private var shown: Shown? = null
  private var enteredFor: KeepAliveSession? = null

  fun started(session: Int) {
    when (val latest = latestSession.value) {
      null -> foreground.leave()
      is LatestSession.Ended -> enterAndLeave(latest.session.opening)
      is LatestSession.Held -> enterHeld(latest.session, session)
    }
  }

  private fun enterAndLeave(notice: DrawnNotice) {
    foreground.enter(notice)
    foreground.leave()
  }

  private fun enterHeld(held: KeepAliveSession, startedFor: Int) {
    val notice = shown?.takeIf { it.session === held }?.notice ?: held.opening
    if (foreground.enter(notice)) {
      enteredFor = held
      if (following == null) following = scope.launch { follow() }
    } else {
      if (held.id == startedFor) held.losses.refused()
      foreground.leave()
    }
  }

  fun timedOut() {
    following?.cancel()
    following = null
    foreground.leave()
    enteredFor?.takeIf { it === latestSession.value.held }?.losses?.backgroundTimeRanOut()
    enteredFor = null
  }

  private suspend fun follow() {
    latestSession.map { it.held }.collectLatest { session ->
      if (session == null) {
        foreground.leave()
      } else {
        session.shown.filterNotNull().collect { notice ->
          shown = Shown(session, notice)
          foreground.show(notice)
        }
      }
    }
  }
}
