package dev.marzahn.gloriana.android.tasks

import dev.marzahn.gloriana.ui.tasks.DrawnNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

internal interface Foreground {
  fun enter(notice: DrawnNotice): Boolean

  fun show(notice: DrawnNotice)

  fun leave()
}

private class Shown(val session: KeepAliveSession, val notice: DrawnNotice)

internal class TaskForeground(
  private val sessions: StateFlow<KeepAliveSession?>,
  private val lastOpening: () -> DrawnNotice,
  private val foreground: Foreground,
  private val scope: CoroutineScope,
) {
  private var following: Job? = null
  private var shown: Shown? = null
  private var enteredFor: KeepAliveSession? = null

  fun started(session: Int) {
    val current = sessions.value
    val notice = shown?.takeIf { it.session === current }?.notice ?: current?.opening ?: lastOpening()
    if (!foreground.enter(notice)) {
      current?.takeIf { it.id == session }?.losses?.refused()
      foreground.leave()
      return
    }
    if (current == null) {
      foreground.leave()
      return
    }
    enteredFor = current
    if (following == null) following = scope.launch { follow() }
  }

  fun timedOut() {
    following?.cancel()
    following = null
    foreground.leave()
    enteredFor?.takeIf { it === sessions.value }?.losses?.backgroundTimeRanOut()
    enteredFor = null
  }

  private suspend fun follow() {
    sessions.collectLatest { session ->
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
