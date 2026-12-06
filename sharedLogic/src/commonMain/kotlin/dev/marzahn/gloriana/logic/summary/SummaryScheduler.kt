package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.logic.tasks.TaskRunner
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
  private val warnings: SummaryWarnings,
  private val tasks: TaskRunner,
  private val problems: ProblemLog,
) {
  private val gate = Mutex()
  private var nextToken = 0L
  private val running = mutableMapOf<Uuid, Long>()
  private val activeChats = MutableStateFlow<Set<Uuid>>(emptySet())
  private val pendingRecheck = mutableSetOf<Uuid>()
  private val pendingRegenerations = mutableMapOf<Uuid, ArrayDeque<Uuid>>()
  private val liveFailures = MutableStateFlow<Map<Uuid, SummaryFailure>>(emptyMap())

  fun observeFailure(chatId: Uuid): Flow<SummaryFailure?> =
    combine(activeChats, liveFailures, warnings.observe()) { active, live, persisted ->
      live[chatId] ?: persisted[chatId]?.takeUnless { chatId in active && it == SummaryFailure.Interrupted }
    }.distinctUntilChanged()

  fun observeRunning(chatId: Uuid): Flow<Boolean> = activeChats.map { chatId in it }.distinctUntilChanged()

  suspend fun onMessageSaved(chatId: Uuid) {
    failingAs({ Result.failure(it) }) {
      val marked = gate.withLock {
        if (chatId in running) {
          pendingRecheck.add(chatId)
          true
        } else {
          false
        }
      }
      if (!marked) {
        val due = runner.nextDueWork(chatId)
        if (due != null) enqueue(chatId, regenerateId = null, initialWork = due)
      }
      Result.success(Unit)
    }.onFailure { cause ->
      problems.record("Summary check after saved message failed", cause)
      liveFailures.update { it + (chatId to SummaryFailure.Failed) }
      warnings.markFailed(chatId, SummaryFailure.Failed)
    }
  }

  suspend fun regenerate(snippetId: Uuid) {
    val snippet = failingAs({ cause ->
      problems.record("Snippet could not be loaded for regeneration", cause)
      null
    }) { snippets.find(snippetId) } ?: return
    enqueue(snippet.chatId, regenerateId = snippetId, initialWork = null)
  }

  private suspend fun enqueue(chatId: Uuid, regenerateId: Uuid?, initialWork: DueSummaryWork?) {
    gate.withLock {
      if (regenerateId != null) {
        val queue = pendingRegenerations.getOrPut(chatId) { ArrayDeque() }
        if (regenerateId !in queue) queue.addLast(regenerateId)
      } else if (chatId in running) {
        pendingRecheck.add(chatId)
        return
      }
      if (chatId !in running) {
        val token = ++nextToken
        running[chatId] = token
        activeChats.update { it + chatId }
        launchChatTask(chatId, token, initialWork)
      }
    }
  }

  private fun launchChatTask(chatId: Uuid, token: Long, initialWork: DueSummaryWork?) {
    val notice = MutableStateFlow<TaskNotice>(TaskNotice.Summary(chatId))
    tasks.launch(
      notice = notice,
      onBackgroundTimeOut = {
        liveFailures.update { it + (chatId to SummaryFailure.BackgroundTimeRanOut) }
        warnings.markFailed(chatId, SummaryFailure.BackgroundTimeRanOut)
      },
    ) {
      try {
        drainChat(chatId, token, initialWork)
      } catch (ended: CancellationException) {
        withContext(NonCancellable) { releaseIfCurrent(chatId, token) }
        throw ended
      }
    }
  }

  private suspend fun drainChat(chatId: Uuid, token: Long, initialWork: DueSummaryWork?) {
    var carriedWork = initialWork
    var keepGoing = true
    while (keepGoing) {
      val nextRegen = nextRegeneration(chatId)
      val result = runStep(chatId, nextRegen, carriedWork)
      carriedWork = null
      keepGoing = when (result) {
        null -> !finishIfNoPending(chatId, token)
        SummaryJobResult.Saved -> {
          liveFailures.update { it - chatId }
          warnings.clear(chatId)
          true
        }
        SummaryJobResult.Skipped -> true
        SummaryJobResult.ChatGone -> {
          liveFailures.update { it - chatId }
          warnings.clear(chatId)
          releaseIfCurrent(chatId, token)
          false
        }
        is SummaryJobResult.Failed -> {
          liveFailures.update { it + (chatId to result.failure) }
          warnings.markFailed(chatId, result.failure)
          !finishIfNoPending(chatId, token)
        }
      }
    }
  }

  private suspend fun runStep(chatId: Uuid, nextRegen: Uuid?, carriedWork: DueSummaryWork?): SummaryJobResult? =
    failingAs({ cause ->
      problems.record("A summarisation job failed", cause)
      SummaryJobResult.Failed(SummaryFailure.Failed)
    }) {
      if (nextRegen != null) {
        warnings.markInFlight(chatId)
        runner.runRegenerate(nextRegen)
      } else {
        val work = carriedWork ?: runner.nextDueWork(chatId) ?: return@failingAs null
        warnings.markInFlight(chatId)
        runner.runWork(chatId, work)
      }
    }

  private suspend fun nextRegeneration(chatId: Uuid): Uuid? = gate.withLock {
    val queue = pendingRegenerations[chatId] ?: return@withLock null
    val next = queue.removeFirstOrNull()
    if (queue.isEmpty()) pendingRegenerations.remove(chatId)
    next
  }

  private suspend fun finishIfNoPending(chatId: Uuid, token: Long): Boolean = gate.withLock {
    val hasRegen = pendingRegenerations[chatId]?.isNotEmpty() == true
    val hasRecheck = pendingRecheck.remove(chatId)
    if (hasRegen || hasRecheck) {
      false
    } else {
      if (running[chatId] == token) {
        running.remove(chatId)
        activeChats.update { it - chatId }
      }
      true
    }
  }

  private suspend fun releaseIfCurrent(chatId: Uuid, token: Long) = gate.withLock {
    if (running[chatId] != token) return@withLock
    running.remove(chatId)
    activeChats.update { it - chatId }
    pendingRecheck.remove(chatId)
    pendingRegenerations.remove(chatId)
  }
}
