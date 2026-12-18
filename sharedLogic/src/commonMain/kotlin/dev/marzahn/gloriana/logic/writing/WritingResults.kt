package dev.marzahn.gloriana.logic.writing

import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import kotlin.uuid.Uuid

sealed interface WritingStartResult {
  data object Started : WritingStartResult

  data object NothingToImprove : WritingStartResult

  data object GenerationRunning : WritingStartResult

  data object ChatGone : WritingStartResult

  data object NoConnection : WritingStartResult

  data object ConnectionGone : WritingStartResult

  data object ConnectionUnreadable : WritingStartResult

  data class KeysNotReady(val connection: Connection, val error: ModelApiError) : WritingStartResult
}

sealed interface LiveWritingImprovement {
  val originalDraft: String

  data class Writing(override val originalDraft: String, val arrived: String) : LiveWritingImprovement

  data class Improved(override val originalDraft: String, val text: String) : LiveWritingImprovement

  data class Stopped(override val originalDraft: String) : LiveWritingImprovement

  data class Failed(
    override val originalDraft: String,
    val failure: ReplyFailure,
    val connection: Connection,
    val logId: Uuid?,
  ) : LiveWritingImprovement
}
