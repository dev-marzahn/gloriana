package dev.marzahn.gloriana.logic.tasks

import kotlinx.coroutines.flow.Flow

interface KeepAliveLosses {
  fun refused()

  fun backgroundTimeRanOut()
}

fun interface TaskHold {
  fun release()
}

interface KeepAlive {
  suspend fun start(opening: BackgroundNotice, shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses)

  fun stop()

  fun holdWhileRunning(): TaskHold
}
