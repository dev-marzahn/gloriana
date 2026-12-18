package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.uuid.Uuid

internal sealed interface ClaimedStart<out R> {
  class Refused<R>(val result: R) : ClaimedStart<R>

  class Launch<R>(
    val generation: TrackedGeneration<*>,
    val result: R,
    val notice: TaskNotice = TaskNotice.Reply(generation.chatId),
    val onBackgroundTimeOut: suspend () -> Unit,
    val write: suspend () -> Unit,
  ) : ClaimedStart<R>
}

internal class ChatTaskLauncher(
  private val runner: TaskRunner,
  private val live: LiveReplies,
) {
  suspend fun <R> start(
    chatId: Uuid,
    alreadyRunning: R,
    prepare: suspend () -> ClaimedStart<R>,
  ): R {
    if (!live.claim(chatId)) return alreadyRunning
    val planned = runCatching { prepare() }.onFailure { live.release(chatId) }.getOrThrow()
    return when (planned) {
      is ClaimedStart.Refused -> planned.result.also { live.release(chatId) }
      is ClaimedStart.Launch -> planned.result.also { launch(planned) }
    }
  }

  private fun launch(planned: ClaimedStart.Launch<*>) {
    val generation = planned.generation
    live.track(generation)
    val notice = MutableStateFlow(planned.notice).asStateFlow()
    runner.launch(notice, planned.onBackgroundTimeOut) { planned.write() }
      .invokeOnCompletion { live.forget(generation) }
  }
}

internal class GenerationStarts(
  private val preparation: ReplyPreparation,
  private val launcher: ChatTaskLauncher,
) {
  suspend fun start(
    chatId: Uuid,
    plan: suspend (ReplyMaterial) -> ClaimedStart<ReplyStartResult>,
  ): ReplyStartResult = launcher.start(chatId, alreadyRunning = ReplyStartResult.ReplyRunning) {
    when (val prepared = preparation.prepare(chatId)) {
      is Preparation.Refused -> ClaimedStart.Refused(prepared.result)
      is Preparation.Ready -> plan(prepared.material)
    }
  }
}
