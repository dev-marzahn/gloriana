package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.chat.storage.DraftSettled
import dev.marzahn.gloriana.logic.chat.storage.ReplyRows
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

private sealed interface Saving {
  class Done(val settled: DraftSettled) : Saving

  class FailedSwipeSaved(val failure: HeldFailure) : Saving

  class NotSaved(val failure: ReplyFailure) : Saving

  data object MessageGone : Saving
}

internal class ReplyRun(
  private val generations: GenerationRun,
  private val rows: ReplyRows,
  private val live: LiveReplies,
  private val log: ProblemLog,
  private val summary: SummaryScheduler,
  private val contextLogs: ContextLogs,
) {
  suspend fun writeAndSettle(reply: RunningReply) {
    val end = generations.firstEnd(reply)
    withContext(NonCancellable) { settle(reply, end) }
  }

  suspend fun settleCutOffByBackgroundTime(reply: RunningReply) =
    settle(reply, GenerationEnd.Unfinished(UnfinishedWhy.BackgroundTimeRanOut))

  suspend fun keepIfNotSaved(reply: RunningReply) {
    val kept = GenerationEnd.Unfinished(UnfinishedWhy.Stopped)
    if (reply.endsWith(kept) || reply.end == GenerationEnd.Discarded) saveAndShow(reply, kept)
  }

  private suspend fun settle(reply: RunningReply, end: GenerationEnd) {
    if (!reply.endsWith(end)) return
    when (end) {
      GenerationEnd.ChatRemoved, GenerationEnd.Discarded -> live.settledReplies.change { it - reply.chatId }
      is GenerationEnd.Saved -> saveAndShow(reply, end)
    }
  }

  private suspend fun saveAndShow(reply: RunningReply, end: GenerationEnd.Saved) {
    val saving = saved(reply, end)
    if (saving is Saving.FailedSwipeSaved) {
      live.heldFailures.remember(reply.chatId, reply.draft.messageId, reply.draft.id, saving.failure)
    }
    live.settledReplies.change { shown -> shownAfter(shown, reply, end, saving) }
    val stoppedByUser = end is GenerationEnd.Unfinished && end.why == UnfinishedWhy.Stopped
    if (!stoppedByUser && saving != Saving.MessageGone) live.finishedOrFailed.emit(reply.chatId)
    val savedMessage = saving is Saving.Done &&
      (saving.settled == DraftSettled.SwipeAdded || saving.settled == DraftSettled.SwipeExtended)
    val canSchedule = end is GenerationEnd.Completed ||
      (end is GenerationEnd.Unfinished && end.why != UnfinishedWhy.BackgroundTimeRanOut)
    if (savedMessage && canSchedule) summary.onMessageSaved(reply.chatId)
  }

  private suspend fun saved(reply: RunningReply, end: GenerationEnd.Saved): Saving = failingAs({ cause ->
    log.record("A reply could not be saved", cause)
    Saving.NotSaved(cause.notSavedFailure())
  }) {
    val settled = rows.settle(reply.draft, reply.arrived.value, end.swipeEnd, end.writes)
      ?: return@failingAs Saving.MessageGone
    if (!settled.rewrites.isEmpty) {
      reply.logId?.let { logId -> contextLogs.recordRegexRewrite(logId, settled.rewrites) }
    }
    if (end is GenerationEnd.Failed && settled.settled == DraftSettled.SwipeAdded) {
      Saving.FailedSwipeSaved(HeldFailure(end.failure, reply.material.connection))
    } else {
      Saving.Done(settled.settled)
    }
  }

  private fun shownAfter(
    shown: Map<Uuid, LiveReply>,
    reply: RunningReply,
    end: GenerationEnd.Saved,
    saving: Saving,
  ): Map<Uuid, LiveReply> {
    val kept = (end as? GenerationEnd.Kept)?.let { shown + (reply.chatId to reply.shown(it)) }
    return when (saving) {
      is Saving.NotSaved -> shown + (reply.chatId to reply.failed(saving.failure, reply.logId))
      Saving.MessageGone -> shown - reply.chatId
      is Saving.FailedSwipeSaved -> kept ?: (shown - reply.chatId)
      is Saving.Done -> when (saving.settled) {
        DraftSettled.MessageRemoved, DraftSettled.PreviousSwipeKept -> shown
        DraftSettled.SwipeAdded, DraftSettled.SwipeExtended, DraftSettled.ContinuationDropped ->
          kept ?: (shown - reply.chatId)
      }
    }
  }
}

private fun RunningReply.failed(failure: ReplyFailure, logId: Uuid?) =
  LiveReply.Failed(draft.messageId, kind, failure, material.connection, logId)

private fun RunningReply.shown(end: GenerationEnd.Kept): LiveReply = when (end) {
  is GenerationEnd.Failed -> failed(end.failure, end.logId)
  is GenerationEnd.Unfinished -> LiveReply.Unfinished(draft.messageId, kind, end.why)
}
