package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.prompt.AssemblyWritesCommit
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class ImpersonationRun(
  private val generations: GenerationRun,
  private val live: LiveReplies,
  private val assemblyWrites: AssemblyWritesCommit,
  private val log: ProblemLog,
) {
  suspend fun writeAndSettle(impersonation: RunningImpersonation) {
    val end = generations.firstEnd(impersonation)
    withContext(NonCancellable) {
      if (impersonation.endsWith(end)) show(impersonation, committed(impersonation, end))
    }
  }

  fun settleCutOffByBackgroundTime(impersonation: RunningImpersonation) {
    val end = GenerationEnd.Unfinished(UnfinishedWhy.BackgroundTimeRanOut)
    if (impersonation.endsWith(end)) show(impersonation, end)
  }

  private suspend fun committed(impersonation: RunningImpersonation, end: GenerationEnd): GenerationEnd =
    when (end) {
      GenerationEnd.ChatRemoved, GenerationEnd.Discarded -> end
      is GenerationEnd.Saved -> failingAs({ cause ->
        log.record("An impersonation's prompt writes could not be saved", cause)
        GenerationEnd.Failed(cause.notSavedFailure(), impersonation.logId)
      }) { end.also { assemblyWrites.commit(impersonation.chatId, it.writes) } }
    }

  private fun show(impersonation: RunningImpersonation, end: GenerationEnd) {
    val text = impersonation.arrived.value.text
    val settled = when (end) {
      GenerationEnd.ChatRemoved, GenerationEnd.Discarded -> null
      is GenerationEnd.Completed -> LiveImpersonation.Written(text, cutOff = null)
      is GenerationEnd.Unfinished -> LiveImpersonation.Written(text, cutOff = end.why)
      is GenerationEnd.Failed -> LiveImpersonation.Failed(end.failure, impersonation.material.connection)
    }
    val chatId = impersonation.chatId
    live.settledImpersonations.change { shown -> settled?.let { shown + (chatId to it) } ?: (shown - chatId) }
  }
}
