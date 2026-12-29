package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import dev.marzahn.gloriana.logic.tasks.ranOutOfBackgroundTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

private const val JOB_FAILED = "A summarisation job failed"

internal class ChatSummaryRuns(
  private val dueSummaries: DueSummaries,
  private val runner: SummaryJobRunner,
  private val state: SummaryRunState,
  private val queue: ChatStepQueue,
  private val tasks: TaskRunner,
  private val problems: ProblemLog,
) {
  suspend fun askForSummary(chatId: Uuid, setup: SummarySetupFingerprint) {
    val isAnswered = queue.askIfRunning(chatId, setup) ||
      startIfDue(chatId, isWanted = { state.stoppedBy(chatId) != setup })
    if (!isAnswered) queue.askIfRunning(chatId, setup)
  }

  suspend fun startIfDue(chatId: Uuid, isWanted: suspend () -> Boolean = { true }): Boolean {
    val due = dueSummaries.next(chatId)
    val token = due?.let { queue.startIf(chatId, isWanted) } ?: return false
    launch(chatId, token) { SummaryStep.Work(chatId, due) }
    return true
  }

  suspend fun startRegeneration(chatId: Uuid, snippetId: Uuid) {
    val token = queue.startRegeneration(chatId, snippetId) ?: return
    launch(chatId, token) { nextStep(chatId, token) }
  }

  suspend fun <T> check(chatId: Uuid, problem: String, work: suspend () -> T): T? =
    failingAs({ Result.failure(it) }) { Result.success(work()) }
      .onFailure { cause ->
        problems.record(problem, cause)
        state.recordFailureOutsideRequest(chatId, SummaryFailure.Failed)
      }
      .getOrNull()

  private fun launch(chatId: Uuid, token: Long, firstStep: suspend () -> SummaryStep?) {
    var currentStep: SummaryStep? = null
    tasks.launch(
      notice = MutableStateFlow(TaskNotice.Summary(chatId)),
      onBackgroundTimeOut = {
        val timedOut = currentStep
        if (timedOut != null) {
          timedOut.onFailed(state, SummaryFailure.BackgroundTimeRanOut)
        } else {
          state.recordFailureOutsideRequest(chatId, SummaryFailure.BackgroundTimeRanOut)
        }
        queue.releaseIfCurrent(chatId, token)
      },
    ) {
      try {
        var step = firstStep()
        while (step != null) {
          currentStep = step
          val result = run(step)
          currentStep = null
          step = stepAfter(step, result, token)
        }
      } catch (ended: CancellationException) {
        if (!ended.ranOutOfBackgroundTime) withContext(NonCancellable) { queue.releaseIfCurrent(chatId, token) }
        throw ended
      }
    }
  }

  private suspend fun run(step: SummaryStep): SummaryJobResult {
    step.onStart(state)
    return try {
      failingAs({ cause ->
        problems.record(JOB_FAILED, cause)
        SummaryJobResult.Failed(SummaryFailure.Failed)
      }) { step.run(runner) }
    } finally {
      step.onFinish(state)
    }
  }

  private suspend fun stepAfter(step: SummaryStep, result: SummaryJobResult, token: Long): SummaryStep? =
    when (result) {
      SummaryJobResult.Saved -> {
        step.onSaved(state)
        nextStep(step.chatId, token)
      }
      SummaryJobResult.Skipped -> {
        step.onSkipped(state)
        nextStep(step.chatId, token)
      }
      SummaryJobResult.ChatGone -> {
        state.clearChat(step.chatId)
        queue.releaseIfCurrent(step.chatId, token)
        null
      }
      is SummaryJobResult.Failed -> {
        step.onFailed(state, result.failure)
        askedStep(step.chatId, token)
      }
    }

  private suspend fun nextStep(chatId: Uuid, token: Long): SummaryStep? {
    val step = regenerateStep(chatId) ?: if (state.stoppedBy(chatId) == null) dueStep(chatId) else null
    return step ?: askedStep(chatId, token)
  }

  private suspend fun askedStep(chatId: Uuid, token: Long): SummaryStep? {
    while (!queue.finishUnlessAsked(chatId, token, state.stoppedBy(chatId))) {
      val step = regenerateStep(chatId) ?: dueStep(chatId)
      if (step != null) return step
    }
    return null
  }

  private suspend fun regenerateStep(chatId: Uuid): SummaryStep? =
    queue.nextRegeneration(chatId)?.let { SummaryStep.Regenerate(chatId, it) }

  private suspend fun dueStep(chatId: Uuid): SummaryStep? {
    queue.answerSummaryAsks(chatId)
    return check(chatId, JOB_FAILED) { dueSummaries.next(chatId) }?.let { SummaryStep.Work(chatId, it) }
  }
}

private sealed class SummaryStep(val chatId: Uuid) {
  open suspend fun onStart(state: SummaryRunState) = Unit

  open fun onFinish(state: SummaryRunState) = Unit

  open suspend fun onSkipped(state: SummaryRunState) = Unit

  abstract suspend fun run(runner: SummaryJobRunner): SummaryJobResult

  abstract suspend fun onSaved(state: SummaryRunState)

  abstract suspend fun onFailed(state: SummaryRunState, failure: SummaryFailure.Live)

  class Work(chatId: Uuid, private val work: DueSummaryWork) : SummaryStep(chatId) {
    override suspend fun onStart(state: SummaryRunState) = state.markInFlight(chatId)

    override suspend fun onSkipped(state: SummaryRunState) = state.settleSkippedRun(chatId)

    override suspend fun run(runner: SummaryJobRunner): SummaryJobResult = runner.runWork(chatId, work)

    override suspend fun onSaved(state: SummaryRunState) = state.clearChatFailure(chatId)

    override suspend fun onFailed(state: SummaryRunState, failure: SummaryFailure.Live) =
      state.recordChatFailure(chatId, failure)
  }

  class Regenerate(chatId: Uuid, private val snippetId: Uuid) : SummaryStep(chatId) {
    override suspend fun onStart(state: SummaryRunState) = state.regenerations.begin(chatId, snippetId)

    override fun onFinish(state: SummaryRunState) = state.regenerations.end(chatId)

    override suspend fun run(runner: SummaryJobRunner): SummaryJobResult = runner.runRegenerate(snippetId)

    override suspend fun onSaved(state: SummaryRunState) = state.regenerations.clearFailure(chatId, snippetId)

    override suspend fun onFailed(state: SummaryRunState, failure: SummaryFailure.Live) =
      state.regenerations.recordFailure(chatId, snippetId, failure)
  }
}
