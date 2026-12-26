package dev.marzahn.gloriana.ui.rendering.web.live

import dev.marzahn.gloriana.ui.rendering.web.DEFAULT_DEVTOOLS_TIMEOUT
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlin.time.Duration

private val PAGE_ANSWER_LIMIT: Duration = LIVE_TOGGLE_PATIENCE + DEFAULT_DEVTOOLS_TIMEOUT

internal fun SectionMoving.onTap(
  scope: CoroutineScope,
  deadlines: MoveDeadlines,
  wait: suspend (Duration) -> Unit = ::waitInRealTime,
  pageTapped: (SectionTap) -> Deferred<Unit> = { CompletableDeferred(Unit) },
  shownHeightPx: () -> Int,
): (SectionTap) -> Unit = { tap ->
  val pageAnswered = pageTapped(tap)
  val move = start(shownHeightPx())
  tap.whenDecided { if (tap.section == null) move.end() }
  scope.launch {
    pageAnswered.awaitAtMost(PAGE_ANSWER_LIMIT, wait)
    deadlines.endInTime(move, wait)
  }
}

internal fun SectionMoving.showDrawn(heightPx: Int, settled: Boolean) {
  show(heightPx)
  if (settled) endOnceMoved()
}

private suspend fun Deferred<Unit>.awaitAtMost(limit: Duration, wait: suspend (Duration) -> Unit) {
  if (isCompleted) return
  coroutineScope {
    val limitPassed = launch { wait(limit) }
    select {
      onAwait {}
      limitPassed.onJoin {}
    }
    limitPassed.cancel()
  }
}

private suspend fun waitInRealTime(duration: Duration, realTime: CoroutineDispatcher = Dispatchers.Default) =
  withContext(realTime) { delay(duration) }
