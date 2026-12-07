package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import kotlin.uuid.Uuid

sealed interface SummaryFailure {
  sealed interface Live : SummaryFailure

  data object NoConnection : Live

  data object ConnectionUnreadable : Live

  data object BackgroundTimeRanOut : Live

  data object Interrupted : Live

  data object Refused : Live

  data object StorageFull : Live

  data object Failed : Live

  data class Host(val error: ModelApiError, val connection: Connection, val logId: Uuid?) : Live

  data object Restored : SummaryFailure
}

data class SummaryFailureOccurrence(val id: Long, val failure: SummaryFailure) {
  companion object {
    const val RESTORED_ID = 0L

    fun restored(failure: SummaryFailure) = SummaryFailureOccurrence(RESTORED_ID, failure)
  }
}
