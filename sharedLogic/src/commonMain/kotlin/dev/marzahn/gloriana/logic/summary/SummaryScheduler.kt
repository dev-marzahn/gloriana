package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class SummaryScheduler internal constructor(
  dueSummaries: DueSummaries,
  runner: SummaryJobRunner,
  private val setups: SummarySetups,
  private val snippets: SnippetRepository,
  warnings: SummaryWarnings,
  tasks: TaskRunner,
  private val problems: ProblemLog,
) {
  private val state = SummaryRunState(warnings)
  private val queue = ChatStepQueue(state)
  private val runs = ChatSummaryRuns(dueSummaries, runner, state, queue, tasks, problems)

  fun observeFailure(chatId: Uuid): Flow<SummaryFailure?> =
    observeFailureOccurrence(chatId).map { it?.failure }.distinctUntilChanged()

  fun observeFailureOccurrence(chatId: Uuid): Flow<SummaryFailureOccurrence?> =
    state.observeFailureOccurrence(chatId)

  fun observeRunning(chatId: Uuid): Flow<Boolean> = state.activeChats.map { chatId in it }.distinctUntilChanged()

  fun observeRegeneratingSnippet(chatId: Uuid): Flow<Uuid?> = state.regenerations.observeRunning(chatId)

  fun observeRegenerationFailures(chatId: Uuid): Flow<Map<Uuid, SummaryFailure>> =
    combine(state.regenerations.observeFailures(chatId), snippets.observeSnippets(chatId)) { failures, live ->
      if (failures.isEmpty()) {
        emptyMap()
      } else {
        val liveIds = live.mapTo(mutableSetOf()) { it.id }
        failures.filterKeys { it in liveIds }
      }
    }.distinctUntilChanged()

  suspend fun onMessageSaved(chatId: Uuid) {
    runs.check(chatId, "Summary check after saved message failed") {
      setups.fingerprintFor(chatId)?.let { askForSummary(chatId, it) }
    }
  }

  private suspend fun askForSummary(chatId: Uuid, setup: SummarySetupFingerprint) {
    val isAnswered = queue.askIfRunning(chatId, setup) ||
      runs.startIfDue(chatId, isWanted = { state.stoppedBy(chatId) != setup })
    if (!isAnswered) queue.askIfRunning(chatId, setup)
  }

  suspend fun tryNow(chatId: Uuid) {
    runs.check(chatId, "Summary check for Try now failed") { runs.startIfDue(chatId) }
  }

  suspend fun regenerate(snippetId: Uuid) {
    val snippet = failingAs({ cause ->
      problems.record("Snippet could not be loaded for regeneration", cause)
      null
    }) { snippets.find(snippetId) } ?: return
    runs.startRegeneration(snippet.chatId, snippetId)
  }
}
