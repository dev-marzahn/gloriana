package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import dev.marzahn.gloriana.logic.tasks.ranOutOfBackgroundTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

class SummaryScheduler internal constructor(
  private val runner: SummaryJobRunner,
  private val snippets: SnippetRepository,
  warnings: SummaryWarnings,
  private val tasks: TaskRunner,
  private val problems: ProblemLog,
) {
  private val state = SchedulerState(warnings)
  private val queue = ChatStepQueue(state)

  fun observeFailure(chatId: Uuid): Flow<SummaryFailure?> = state.observeFailure(chatId)

  fun observeFailureOccurrence(chatId: Uuid): Flow<SummaryFailureOccurrence?> =
    state.observeFailureOccurrence(chatId)

  fun observeRunning(chatId: Uuid): Flow<Boolean> = state.activeChats.map { chatId in it }.distinctUntilChanged()

  fun observeRegeneratingSnippet(chatId: Uuid): Flow<Uuid?> =
    state.regeneratingSnippets.map { it[chatId] }.distinctUntilChanged()

  fun observeRegenerationFailures(chatId: Uuid): Flow<Map<Uuid, SummaryFailure>> =
    combine(state.regenerationFailures.observe(chatId), snippets.observeSnippets(chatId)) { failures, live ->
      if (failures.isEmpty()) {
        emptyMap()
      } else {
        val liveIds = live.mapTo(mutableSetOf()) { it.id }
        failures.filterKeys { it in liveIds }
      }
    }.distinctUntilChanged()

  suspend fun onMessageSaved(chatId: Uuid) {
    failingAs({ Result.failure(it) }) {
      if (!queue.markRecheckIfRunning(chatId)) {
        val due = runner.nextDueWork(chatId)
        if (due != null) queue.enqueue(chatId, regenerateId = null)?.let { launchChatTask(chatId, it, due) }
      }
      Result.success(Unit)
    }.onFailure { cause ->
      problems.record("Summary check after saved message failed", cause)
      state.recordChatFailure(chatId, SummaryFailure.Failed)
    }
  }

  suspend fun regenerate(snippetId: Uuid) {
    val snippet = failingAs({ cause ->
      problems.record("Snippet could not be loaded for regeneration", cause)
      null
    }) { snippets.find(snippetId) } ?: return
    queue.enqueue(snippet.chatId, regenerateId = snippetId)?.let { token ->
      launchChatTask(snippet.chatId, token, initialWork = null)
    }
  }

  private fun launchChatTask(chatId: Uuid, token: Long, initialWork: DueSummaryWork?) {
    val notice = MutableStateFlow<TaskNotice>(TaskNotice.Summary(chatId))
    var currentStep: SummaryStep? = null
    tasks.launch(
      notice = notice,
      onBackgroundTimeOut = {
        val timedOut = currentStep
        if (timedOut != null) {
          timedOut.onFailed(state, SummaryFailure.BackgroundTimeRanOut)
        } else {
          state.recordChatFailure(chatId, SummaryFailure.BackgroundTimeRanOut)
        }
        queue.releaseIfCurrent(chatId, token)
      },
    ) {
      try {
        drainChat(chatId, token, initialWork) { currentStep = it }
      } catch (ended: CancellationException) {
        if (!ended.ranOutOfBackgroundTime) withContext(NonCancellable) { queue.releaseIfCurrent(chatId, token) }
        throw ended
      }
    }
  }

  private suspend fun drainChat(
    chatId: Uuid,
    token: Long,
    initialWork: DueSummaryWork?,
    onStep: (SummaryStep?) -> Unit,
  ) {
    var carriedWork = initialWork
    var keepGoing = true
    while (keepGoing) {
      val step = nextStep(chatId, carriedWork)
      carriedWork = null
      if (step == null) {
        keepGoing = !queue.finishIfNoPending(chatId, token)
      } else {
        onStep(step)
        val result = runStep(step)
        onStep(null)
        keepGoing = when (result) {
          SummaryJobResult.Saved -> {
            step.onSaved(state)
            true
          }
          SummaryJobResult.Skipped -> true
          SummaryJobResult.ChatGone -> {
            state.clearChat(chatId)
            queue.releaseIfCurrent(chatId, token)
            false
          }
          is SummaryJobResult.Failed -> {
            step.onFailed(state, result.failure)
            !queue.finishIfNoPending(chatId, token)
          }
        }
      }
    }
  }

  private suspend fun nextStep(chatId: Uuid, carriedWork: DueSummaryWork?): SummaryStep? {
    val regenId = queue.pollRegeneration(chatId)
    if (regenId != null) return SummaryStep.Regenerate(chatId, regenId)
    val work = carriedWork ?: failingAs({ Result.failure(it) }) {
      Result.success(runner.nextDueWork(chatId))
    }.onFailure { cause ->
      problems.record("A summarisation job failed", cause)
      state.recordChatFailure(chatId, SummaryFailure.Failed)
    }.getOrNull()
    return work?.let { SummaryStep.Work(chatId, it) }
  }

  private suspend fun runStep(step: SummaryStep): SummaryJobResult {
    step.onStart(state)
    return try {
      failingAs({ cause ->
        problems.record("A summarisation job failed", cause)
        SummaryJobResult.Failed(SummaryFailure.Failed)
      }) { step.run(runner) }
    } finally {
      step.onFinish(state)
    }
  }
}

private class ChatStepQueue(private val state: SchedulerState) {
  private val gate = Mutex()
  private var nextToken = 0L
  private val running = mutableMapOf<Uuid, Long>()
  private val pendingRecheck = mutableSetOf<Uuid>()
  private val pendingRegenerations = mutableMapOf<Uuid, ArrayDeque<Uuid>>()

  suspend fun markRecheckIfRunning(chatId: Uuid): Boolean = gate.withLock {
    if (chatId in running) {
      pendingRecheck.add(chatId)
      true
    } else {
      false
    }
  }

  suspend fun enqueue(chatId: Uuid, regenerateId: Uuid?): Long? = gate.withLock {
    if (regenerateId != null) {
      val queue = pendingRegenerations.getOrPut(chatId) { ArrayDeque() }
      if (regenerateId !in queue) queue.addLast(regenerateId)
    } else if (chatId in running) {
      pendingRecheck.add(chatId)
      return@withLock null
    }
    if (chatId !in running) {
      val token = ++nextToken
      running[chatId] = token
      state.markActive(chatId)
      token
    } else {
      null
    }
  }

  suspend fun pollRegeneration(chatId: Uuid): Uuid? = gate.withLock {
    val queue = pendingRegenerations[chatId] ?: return@withLock null
    val next = queue.removeFirstOrNull()
    if (queue.isEmpty()) pendingRegenerations.remove(chatId)
    next
  }

  suspend fun finishIfNoPending(chatId: Uuid, token: Long): Boolean = gate.withLock {
    val hasRegen = pendingRegenerations[chatId]?.isNotEmpty() == true
    val hasRecheck = pendingRecheck.remove(chatId)
    if (hasRegen || hasRecheck) {
      false
    } else {
      if (running[chatId] == token) {
        running.remove(chatId)
        state.markIdle(chatId)
      }
      true
    }
  }

  suspend fun releaseIfCurrent(chatId: Uuid, token: Long) = gate.withLock {
    if (running[chatId] != token) return@withLock
    running.remove(chatId)
    state.markIdle(chatId)
    pendingRecheck.remove(chatId)
    pendingRegenerations.remove(chatId)
  }
}

private sealed class SummaryStep(val chatId: Uuid) {
  open suspend fun onStart(state: SchedulerState) = Unit

  open fun onFinish(state: SchedulerState) = Unit

  abstract suspend fun run(runner: SummaryJobRunner): SummaryJobResult

  abstract suspend fun onSaved(state: SchedulerState)

  abstract suspend fun onFailed(state: SchedulerState, failure: SummaryFailure.Live)

  class Work(chatId: Uuid, private val work: DueSummaryWork) : SummaryStep(chatId) {
    override suspend fun onStart(state: SchedulerState) = state.markInFlight(chatId)

    override suspend fun run(runner: SummaryJobRunner): SummaryJobResult = runner.runWork(chatId, work)

    override suspend fun onSaved(state: SchedulerState) = state.clearChatFailure(chatId)

    override suspend fun onFailed(state: SchedulerState, failure: SummaryFailure.Live) =
      state.recordChatFailure(chatId, failure)
  }

  class Regenerate(chatId: Uuid, private val snippetId: Uuid) : SummaryStep(chatId) {
    override suspend fun onStart(state: SchedulerState) = state.beginRegenerating(chatId, snippetId)

    override fun onFinish(state: SchedulerState) = state.endRegenerating(chatId)

    override suspend fun run(runner: SummaryJobRunner): SummaryJobResult = runner.runRegenerate(snippetId)

    override suspend fun onSaved(state: SchedulerState) = state.regenerationFailures.remove(chatId, snippetId)

    override suspend fun onFailed(state: SchedulerState, failure: SummaryFailure.Live) =
      state.regenerationFailures.record(chatId, snippetId, failure)
  }
}

private class RegenerationFailures {
  private val failures = MutableStateFlow<Map<Uuid, Map<Uuid, SummaryFailure>>>(emptyMap())

  fun observe(chatId: Uuid): Flow<Map<Uuid, SummaryFailure>> =
    failures.map { it[chatId].orEmpty() }.distinctUntilChanged()

  fun record(chatId: Uuid, snippetId: Uuid, failure: SummaryFailure) {
    failures.update { all -> all + (chatId to (all[chatId].orEmpty() + (snippetId to failure))) }
  }

  fun remove(chatId: Uuid, snippetId: Uuid) {
    failures.update { all ->
      val remaining = all[chatId].orEmpty() - snippetId
      if (remaining.isEmpty()) all - chatId else all + (chatId to remaining)
    }
  }

  fun clearChat(chatId: Uuid) = failures.update { it - chatId }
}

private data class LiveFailures(
  val nextId: Long = 1L,
  val byChat: Map<Uuid, SummaryFailureOccurrence> = emptyMap(),
)

private class SchedulerState(private val warnings: SummaryWarnings) {
  val activeChats = MutableStateFlow<Set<Uuid>>(emptySet())
  val regeneratingSnippets = MutableStateFlow<Map<Uuid, Uuid>>(emptyMap())
  val regenerationFailures = RegenerationFailures()
  private val liveFailures = MutableStateFlow(LiveFailures())

  fun observeFailureOccurrence(chatId: Uuid): Flow<SummaryFailureOccurrence?> =
    combine(activeChats, liveFailures, warnings.observe()) { active, live, persisted ->
      live.byChat[chatId] ?: persisted[chatId]
        ?.takeUnless { chatId in active && it == SummaryFailure.Interrupted }
        ?.let(SummaryFailureOccurrence::restored)
    }.distinctUntilChanged()

  fun observeFailure(chatId: Uuid): Flow<SummaryFailure?> =
    observeFailureOccurrence(chatId).map { it?.failure }.distinctUntilChanged()

  fun markActive(chatId: Uuid) = activeChats.update { it + chatId }

  fun markIdle(chatId: Uuid) {
    activeChats.update { it - chatId }
    regeneratingSnippets.update { it - chatId }
  }

  suspend fun markInFlight(chatId: Uuid) = warnings.markInFlight(chatId)

  suspend fun recordChatFailure(chatId: Uuid, failure: SummaryFailure.Live) {
    liveFailures.update { current ->
      val id = current.nextId
      current.copy(nextId = id + 1, byChat = current.byChat + (chatId to SummaryFailureOccurrence(id, failure)))
    }
    warnings.markFailed(chatId, failure)
  }

  suspend fun clearChatFailure(chatId: Uuid) {
    liveFailures.update { current -> current.copy(byChat = current.byChat - chatId) }
    warnings.clear(chatId)
  }

  suspend fun clearChat(chatId: Uuid) {
    liveFailures.update { current -> current.copy(byChat = current.byChat - chatId) }
    regenerationFailures.clearChat(chatId)
    warnings.clear(chatId)
  }

  fun beginRegenerating(chatId: Uuid, snippetId: Uuid) {
    regeneratingSnippets.update { it + (chatId to snippetId) }
    regenerationFailures.remove(chatId, snippetId)
  }

  fun endRegenerating(chatId: Uuid) = regeneratingSnippets.update { it - chatId }
}
