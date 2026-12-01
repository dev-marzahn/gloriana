package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.uuid.Uuid

internal sealed interface StartPlan {
  class Refused(val result: ReplyStartResult) : StartPlan

  class Launch(
    val generation: RunningGeneration,
    val result: ReplyStartResult,
    val onBackgroundTimeOut: suspend () -> Unit,
    val write: suspend () -> Unit,
  ) : StartPlan
}

internal class GenerationStarts(
  private val preparation: ReplyPreparation,
  private val runner: TaskRunner,
  private val live: LiveReplies,
) {
  suspend fun start(chatId: Uuid, plan: suspend (ReplyMaterial) -> StartPlan): ReplyStartResult {
    if (!live.claim(chatId)) return ReplyStartResult.ReplyRunning
    val planned = runCatching {
      when (val prepared = preparation.prepare(chatId)) {
        is Preparation.Refused -> StartPlan.Refused(prepared.result)
        is Preparation.Ready -> plan(prepared.material)
      }
    }.onFailure { live.release(chatId) }.getOrThrow()
    return when (planned) {
      is StartPlan.Refused -> planned.result.also { live.release(chatId) }
      is StartPlan.Launch -> planned.result.also { launch(planned) }
    }
  }

  private fun launch(planned: StartPlan.Launch) {
    val generation = planned.generation
    live.track(generation)
    val notice = MutableStateFlow<TaskNotice>(TaskNotice.Reply(generation.chatId)).asStateFlow()
    runner.launch(notice, planned.onBackgroundTimeOut) { planned.write() }
      .invokeOnCompletion { live.forget(generation) }
  }
}
