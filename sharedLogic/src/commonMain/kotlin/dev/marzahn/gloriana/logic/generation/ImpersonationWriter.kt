package dev.marzahn.gloriana.logic.generation

import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

class ImpersonationWriter internal constructor(
  private val starts: GenerationStarts,
  private val run: ImpersonationRun,
  private val live: LiveReplies,
) {
  val impersonations: Flow<Map<Uuid, LiveImpersonation>> = live.impersonations

  suspend fun impersonate(chatId: Uuid): ReplyStartResult = starts.start(chatId) { material ->
    val impersonation = RunningImpersonation(chatId, material)
    forget(chatId)
    ClaimedStart.Launch(
      impersonation,
      ReplyStartResult.Impersonating,
      onBackgroundTimeOut = { run.settleCutOffByBackgroundTime(impersonation) },
    ) { run.writeAndSettle(impersonation) }
  }

  fun forget(chatId: Uuid) = live.settledImpersonations.change { it - chatId }
}
