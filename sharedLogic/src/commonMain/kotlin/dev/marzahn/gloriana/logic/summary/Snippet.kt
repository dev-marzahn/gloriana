package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlin.uuid.Uuid

data class MessageRange(val firstPosition: Long, val lastPosition: Long) {
  init {
    require(firstPosition <= lastPosition) {
      "firstPosition ($firstPosition) must not exceed lastPosition ($lastPosition)"
    }
  }
}

data class Snippet(
  val id: Uuid,
  val chatId: Uuid,
  val layer: Int,
  val position: Long,
  val text: String,
  val stale: Boolean,
  val edited: Boolean,
  val messageRange: MessageRange?,
  val coveredBy: Uuid?,
)

data class SnippetLayer(val layer: Int, val snippets: List<Snippet>)

data class SummarySnapshot(val snippets: List<Snippet>, val lastCoveredPosition: Long?)

data class PromptHistorySnapshot(val messages: List<ChatMessage>, val summary: SummarySnapshot)

data class VerbatimWindow(val lastCoveredPosition: Long?, val messages: List<ChatMessage>) {
  val countedMessages: List<ChatMessage> get() = messages.filterNot { it.hidden }

  val countedSize: Int get() = countedMessages.size

  val firstPosition: Long? get() = messages.firstOrNull()?.position

  val hasCoveredMessages: Boolean get() = lastCoveredPosition != null

  companion object {
    fun of(messages: List<ChatMessage>, lastCoveredPosition: Long?): VerbatimWindow =
      VerbatimWindow(
        lastCoveredPosition,
        lastCoveredPosition?.let { covered -> messages.filter { it.position > covered } } ?: messages,
      )
  }
}

data class SummaryCountdown(
  val countedMessages: Int,
  val threshold: Int,
  val messagesUntilCut: Int,
  val tokenLimit: Int?,
  val tokensUntilCut: TokenCount?,
  val cutDue: Boolean,
  val snippetCount: Int,
  val lastCoveredPosition: Long?,
) {
  val cutDueByCount: Boolean get() = countedMessages >= threshold
}

sealed interface SnippetSaveResult {
  data class Saved(val snippet: Snippet) : SnippetSaveResult

  data object InvalidSources : SnippetSaveResult

  data object StorageFull : SnippetSaveResult

  data object Failed : SnippetSaveResult
}

enum class SnippetWriteResult {
  Saved,
  Gone,
  StorageFull,
  Failed,
}
