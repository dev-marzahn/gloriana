package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.summary.SummaryCountdown
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummaryFailureOccurrence
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

sealed interface SummaryCountdownState {
  data class Counting(val messagesUntilCut: Int, val tokensUntilCut: TokenCount?) : SummaryCountdownState

  data object Writing : SummaryCountdownState

  data object Due : SummaryCountdownState

  data object Overdue : SummaryCountdownState

  data object Stopped : SummaryCountdownState
}

internal fun SummaryCountdown.stateWhen(running: Boolean, failure: SummaryFailure?): SummaryCountdownState = when {
  running -> SummaryCountdownState.Writing
  failure is SummaryFailure.CutOff -> SummaryCountdownState.Stopped
  cutDue && failure != null -> SummaryCountdownState.Overdue
  cutDue -> SummaryCountdownState.Due
  else -> SummaryCountdownState.Counting(messagesUntilCut, tokensUntilCut)
}

data class PresetLeftOutWarning(
  val occurrenceId: Long,
  val presetId: Uuid,
  val presetName: String,
  val snippetCount: Int,
)

data class ChatSummaryUi(
  val snippetCount: Int,
  val lastCoveredPosition: Long?,
  val countdown: SummaryCountdownState,
  val shownFailure: SummaryFailureOccurrence?,
  val presetLeftOut: PresetLeftOutWarning?,
) {
  val writing: Boolean get() = countdown == SummaryCountdownState.Writing
  val hasDivider: Boolean get() = snippetCount > 0 && lastCoveredPosition != null

  companion object {
    val Empty = ChatSummaryUi(
      snippetCount = 0,
      lastCoveredPosition = null,
      countdown = SummaryCountdownState.Counting(0, null),
      shownFailure = null,
      presetLeftOut = null,
    )
  }
}

internal data class ChatSummaryDismissals(
  val failureOccurrenceId: Long? = null,
  val presetOccurrenceId: Long? = null,
)

class SummaryWarningDismissals {
  private val byChat = MutableStateFlow<Map<Uuid, ChatSummaryDismissals>>(emptyMap())

  internal fun observe(chatId: Uuid): Flow<ChatSummaryDismissals> =
    byChat.map { it[chatId] ?: ChatSummaryDismissals() }.distinctUntilChanged()

  fun dismissFailure(chatId: Uuid, occurrenceId: Long) =
    update(chatId) { it.copy(failureOccurrenceId = occurrenceId) }

  fun dismissPreset(chatId: Uuid, occurrenceId: Long) =
    update(chatId) { it.copy(presetOccurrenceId = occurrenceId) }

  private fun update(chatId: Uuid, change: (ChatSummaryDismissals) -> ChatSummaryDismissals) {
    byChat.update { current ->
      val next = change(current[chatId] ?: ChatSummaryDismissals())
      if (next == ChatSummaryDismissals()) current - chatId else current + (chatId to next)
    }
  }
}
