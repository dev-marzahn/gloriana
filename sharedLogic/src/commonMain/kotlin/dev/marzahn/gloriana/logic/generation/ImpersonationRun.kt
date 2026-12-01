package dev.marzahn.gloriana.logic.generation

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class ImpersonationRun(private val generations: GenerationRun, private val live: LiveReplies) {
  suspend fun writeAndSettle(impersonation: RunningImpersonation) {
    val end = generations.firstEnd(impersonation)
    withContext(NonCancellable) { settle(impersonation, end) }
  }

  fun settleCutOffByBackgroundTime(impersonation: RunningImpersonation) =
    settle(impersonation, GenerationEnd.Unfinished(UnfinishedWhy.BackgroundTimeRanOut))

  private fun settle(impersonation: RunningImpersonation, end: GenerationEnd) {
    if (!impersonation.endsWith(end)) return
    val text = impersonation.arrived.value.text
    val settled = when (end) {
      GenerationEnd.ChatRemoved, GenerationEnd.Discarded -> null
      is GenerationEnd.Completed -> LiveImpersonation.Written(text, cutOff = null)
      is GenerationEnd.Unfinished -> LiveImpersonation.Written(text, cutOff = end.why)
      is GenerationEnd.Failed -> LiveImpersonation.Failed(end.failure)
    }
    val chatId = impersonation.chatId
    live.changeImpersonations { shown -> settled?.let { shown + (chatId to it) } ?: (shown - chatId) }
  }
}
