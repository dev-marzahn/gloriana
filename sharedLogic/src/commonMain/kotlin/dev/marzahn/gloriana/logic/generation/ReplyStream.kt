package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.storage.ReplyRows
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private val DRAFT_SAVE_INTERVAL: Duration = 500.milliseconds

internal class ReplyStream(
  private val collector: ReplyCollector,
  private val rows: ReplyRows,
  private val log: ProblemLog,
  private val saveInterval: Duration = DRAFT_SAVE_INTERVAL,
) {
  suspend fun collect(request: ReplyRequest, generation: RunningGeneration): StreamEnd = when (generation) {
    is RunningReply -> collectSavingDraft(request, generation)
    is RunningImpersonation -> collector.collect(request, generation.arrived)
  }

  private suspend fun collectSavingDraft(request: ReplyRequest, reply: RunningReply): StreamEnd = coroutineScope {
    val saving = launch { saveWhileStreaming(reply.draft, reply.arrived) }
    try {
      collector.collect(request, reply.arrived)
    } finally {
      saving.cancel()
    }
  }

  private suspend fun saveWhileStreaming(draft: ReplyDraft, arrived: MutableStateFlow<ReplyText>): Nothing {
    var saved = ReplyText.Empty
    while (true) {
      delay(saveInterval)
      val latest = arrived.value
      if (latest != saved) {
        failingAs({ log.record("A reply draft could not be saved", it) }) { rows.save(draft, latest) }
        saved = latest
      }
    }
  }
}
