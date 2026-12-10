package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.contextlog.FailedRegexScript
import kotlin.uuid.Uuid

data class SummarySourceResult(
  val text: String,
  val regexScripts: List<String> = emptyList(),
  val failedRegexScripts: List<FailedRegexScript> = emptyList(),
)

fun interface SummarySourceTransform {
  suspend fun transform(text: String, chatId: Uuid): SummarySourceResult

  companion object {
    val Identity = SummarySourceTransform { text, _ -> SummarySourceResult(text) }
  }
}
