package dev.marzahn.gloriana.logic.summary

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class SummaryRunProgress internal constructor(
  private val state: SummaryRunState,
  private val snippets: SnippetRepository,
) {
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
}
