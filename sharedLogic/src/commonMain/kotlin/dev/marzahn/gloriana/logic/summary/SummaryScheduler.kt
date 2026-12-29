package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import kotlin.uuid.Uuid

class SummaryScheduler internal constructor(
  private val runs: ChatSummaryRuns,
  private val setups: SummarySetups,
  private val snippets: SnippetRepository,
  private val problems: ProblemLog,
) {
  suspend fun onMessageSaved(chatId: Uuid) {
    runs.check(chatId, "Summary check after saved message failed") {
      setups.fingerprintFor(chatId)?.let { runs.askForSummary(chatId, it) }
    }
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
