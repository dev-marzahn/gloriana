package dev.marzahn.gloriana.logic.summary

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

internal class Regenerations {
  private val running = MutableStateFlow<Map<Uuid, Uuid>>(emptyMap())
  private val failures = MutableStateFlow<Map<Uuid, Map<Uuid, SummaryFailure>>>(emptyMap())

  fun observeRunning(chatId: Uuid): Flow<Uuid?> = running.map { it[chatId] }.distinctUntilChanged()

  fun observeFailures(chatId: Uuid): Flow<Map<Uuid, SummaryFailure>> =
    failures.map { it[chatId].orEmpty() }.distinctUntilChanged()

  fun begin(chatId: Uuid, snippetId: Uuid) {
    running.update { it + (chatId to snippetId) }
    clearFailure(chatId, snippetId)
  }

  fun end(chatId: Uuid) = running.update { it - chatId }

  fun recordFailure(chatId: Uuid, snippetId: Uuid, failure: SummaryFailure) {
    failures.update { all -> all + (chatId to (all[chatId].orEmpty() + (snippetId to failure))) }
  }

  fun clearFailure(chatId: Uuid, snippetId: Uuid) {
    failures.update { all ->
      val remaining = all[chatId].orEmpty() - snippetId
      if (remaining.isEmpty()) all - chatId else all + (chatId to remaining)
    }
  }

  fun clearFailures(chatId: Uuid) = failures.update { it - chatId }
}

private sealed interface LiveOutcome {
  data object NoFailure : LiveOutcome

  data class Failed(val occurrence: SummaryFailureOccurrence) : LiveOutcome
}

private data class LiveOutcomes(
  val nextId: Long = 1L,
  val byChat: Map<Uuid, LiveOutcome> = emptyMap(),
) {
  fun withFailure(chatId: Uuid, failure: SummaryFailure.Live) = LiveOutcomes(
    nextId = nextId + 1,
    byChat = byChat + (chatId to LiveOutcome.Failed(SummaryFailureOccurrence(nextId, failure))),
  )

  fun withoutFailure(chatId: Uuid) = copy(byChat = byChat + (chatId to LiveOutcome.NoFailure))

  fun startingFrom(chatId: Uuid, stored: SummaryFailure?): LiveOutcomes {
    if (chatId in byChat) return this
    val outcome = stored?.let { LiveOutcome.Failed(SummaryFailureOccurrence.restored(it)) } ?: LiveOutcome.NoFailure
    return copy(byChat = byChat + (chatId to outcome))
  }
}

internal class SummaryRunState(private val warnings: SummaryWarnings) {
  val activeChats = MutableStateFlow<Set<Uuid>>(emptySet())
  val regenerations = Regenerations()
  private val liveOutcomes = MutableStateFlow(LiveOutcomes())

  fun observeFailureOccurrence(chatId: Uuid): Flow<SummaryFailureOccurrence?> =
    combine(liveOutcomes, warnings.observe()) { live, persisted ->
      when (val outcome = live.byChat[chatId]) {
        null -> persisted[chatId]?.let(SummaryFailureOccurrence::restored)
        LiveOutcome.NoFailure -> null
        is LiveOutcome.Failed -> outcome.occurrence
      }
    }.distinctUntilChanged()

  suspend fun stoppedBy(chatId: Uuid): SummarySetupFingerprint? {
    val failure = when (val outcome = liveOutcomes.value.byChat[chatId]) {
      null -> warnings.find(chatId)
      LiveOutcome.NoFailure -> null
      is LiveOutcome.Failed -> outcome.occurrence.failure
    }
    return (failure as? SummaryFailure.CutOff)?.setup
  }

  fun markActive(chatId: Uuid) = activeChats.update { it + chatId }

  fun markIdle(chatId: Uuid) {
    activeChats.update { it - chatId }
    regenerations.end(chatId)
  }

  suspend fun markInFlight(chatId: Uuid) {
    val stored = warnings.find(chatId)
    liveOutcomes.update { it.startingFrom(chatId, stored) }
    warnings.markInFlight(chatId)
  }

  suspend fun settleSkippedRun(chatId: Uuid) {
    val before = (liveOutcomes.value.byChat[chatId] as? LiveOutcome.Failed)?.occurrence?.failure
    if (before == null) clearChatFailure(chatId) else warnings.markFailed(chatId, before)
  }

  suspend fun recordFailureOutsideRequest(chatId: Uuid, failure: SummaryFailure.Live) {
    if (stoppedBy(chatId) == null) recordChatFailure(chatId, failure)
  }

  suspend fun recordChatFailure(chatId: Uuid, failure: SummaryFailure.Live) {
    liveOutcomes.update { it.withFailure(chatId, failure) }
    warnings.markFailed(chatId, failure)
  }

  suspend fun clearChatFailure(chatId: Uuid) {
    liveOutcomes.update { it.withoutFailure(chatId) }
    warnings.clear(chatId)
  }

  suspend fun clearChat(chatId: Uuid) {
    regenerations.clearFailures(chatId)
    clearChatFailure(chatId)
  }
}
