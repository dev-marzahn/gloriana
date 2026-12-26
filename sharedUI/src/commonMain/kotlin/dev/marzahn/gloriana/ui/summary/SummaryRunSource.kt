package dev.marzahn.gloriana.ui.summary

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.contextlog.ContextLogSummary
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.generation.SummaryLeftOutOccurrence
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

internal class SchedulerSnapshot(
  val running: Boolean,
  val regeneratingId: Uuid?,
  val chatFailure: SummaryFailure?,
  val regenerationFailures: Map<Uuid, SummaryFailure>,
  val summaryLeftOut: SummaryLeftOutOccurrence?,
  val keptLogs: Set<Uuid>,
)

private class RunState(val running: Boolean, val regeneratingId: Uuid?, val chatFailure: SummaryFailure?)

private class FailureAndLogs(
  val regenerationFailures: Map<Uuid, SummaryFailure>,
  val summaryLeftOut: SummaryLeftOutOccurrence?,
  val keptLogs: Set<Uuid>,
)

class SummaryRunSource(
  private val scheduler: SummaryScheduler,
  private val replies: ReplyWriter,
  private val contextLogs: ContextLogs,
) {
  internal fun observe(chatId: Uuid): Flow<SchedulerSnapshot> {
    val runState = combine(
      scheduler.observeRunning(chatId),
      scheduler.observeRegeneratingSnippet(chatId),
      scheduler.observeFailure(chatId),
      ::RunState,
    )
    val failureAndLogs = combine(
      scheduler.observeRegenerationFailures(chatId),
      replies.summaryLeftOut.map { it[chatId] },
      keptLogsOf(chatId),
      ::FailureAndLogs,
    )
    return combine(runState, failureAndLogs) { r, f ->
      SchedulerSnapshot(
        r.running,
        r.regeneratingId,
        r.chatFailure,
        f.regenerationFailures,
        f.summaryLeftOut,
        f.keptLogs,
      )
    }
  }

  private fun keptLogsOf(chatId: Uuid): Flow<Set<Uuid>> =
    contextLogs.logs(chatId)
      .map<List<ContextLogSummary>, Set<Uuid>> { logs -> logs.mapTo(mutableSetOf()) { it.id } }
      .fallingBackTo(emptySet())
}
