package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import kotlin.uuid.Uuid

sealed interface SummaryFailure {
  data object NoConnection : SummaryFailure

  data object ConnectionUnreadable : SummaryFailure

  data object BackgroundTimeRanOut : SummaryFailure

  data object Interrupted : SummaryFailure

  data object Refused : SummaryFailure

  data object StorageFull : SummaryFailure

  data object Failed : SummaryFailure

  data class Host(val error: ModelApiError, val connection: Connection, val logId: Uuid?) : SummaryFailure
}

data class SummaryFailureOccurrence(val id: Long, val failure: SummaryFailure) {
  companion object {
    const val RESTORED_ID = 0L

    fun restored(failure: SummaryFailure) = SummaryFailureOccurrence(RESTORED_ID, failure)
  }
}
