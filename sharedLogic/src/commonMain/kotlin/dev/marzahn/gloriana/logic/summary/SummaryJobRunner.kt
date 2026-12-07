package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

internal sealed interface SummaryJobResult {
  data object Saved : SummaryJobResult

  data object Skipped : SummaryJobResult

  data object ChatGone : SummaryJobResult

  data class Failed(val failure: SummaryFailure.Live) : SummaryJobResult
}

private class SummaryPlan(val rawSource: String, val commit: suspend (String) -> SummaryJobResult)

internal class SummaryJobRunner(
  private val chats: ChatRepository,
  private val snippets: SnippetRepository,
  private val writes: SnippetWrites,
  private val settings: SummarySettingsStore,
  private val requester: SummaryRequester,
) {
  suspend fun nextDueWork(chatId: Uuid): DueSummaryWork? {
    val chat = chats.chat(chatId).first() ?: return null
    val current = settings.current()
    val window = snippets.observeVerbatimWindow(chatId).first()
    return dueCut(window, current) { requester.countWindowTokens(chat, window.countedMessages) }
      ?: duePromotion(snippets.summary(chatId), current)
  }

  suspend fun runWork(chatId: Uuid, work: DueSummaryWork): SummaryJobResult {
    val chat = chats.chat(chatId).first() ?: return SummaryJobResult.ChatGone
    val speakers = requester.speakers(chat)
    val plan = when (work) {
      is DueSummaryWork.Cut -> SummaryPlan(requester.formatMessages(speakers, work.counted)) { text ->
        writes.saveLayer0Checked(chatId, text, work.range, work.snapshot).toJobResult()
      }
      is DueSummaryWork.Promotion -> SummaryPlan(work.sources.joinToString(SOURCE_JOIN) { it.text }) { text ->
        val ids = work.sources.map { it.id }
        writes.savePromotionChecked(chatId, work.targetLayer, ids, text, work.snapshot).toJobResult()
      }
    }
    return execute(chat, speakers, plan)
  }

  suspend fun runRegenerate(snippetId: Uuid): SummaryJobResult = when (val snippet = snippets.find(snippetId)) {
    null -> SummaryJobResult.Skipped
    else -> when (val chat = chats.chat(snippet.chatId).first()) {
      null -> SummaryJobResult.ChatGone
      else -> {
        val speakers = requester.speakers(chat)
        regenerationPlan(chat, speakers, snippet)?.let { execute(chat, speakers, it) } ?: SummaryJobResult.Skipped
      }
    }
  }

  private suspend fun regenerationPlan(chat: Chat, speakers: SummarySpeakers, snippet: Snippet): SummaryPlan? =
    if (snippet.layer == 0) {
      snippet.messageRange?.let { range ->
        val inRange = chats.messages(chat.id).first().filter { it.position in range.firstPosition..range.lastPosition }
        val counted = VerbatimWindow(lastCoveredPosition = null, messages = inRange).countedMessages
        val sources = RegenerationSources.Messages(range, snapshotMessages(inRange, range))
        SummaryPlan(requester.formatMessages(speakers, counted)) { text ->
          writes.saveRegenerated(snippet.id, text, sources).toJobResult()
        }
      }
    } else {
      snippets.sourcesOf(snippet.id).takeIf { it.isNotEmpty() }?.let { children ->
        val sources = RegenerationSources.Snippets(snapshotSnippets(children))
        val rawSource = children.sortedBy { it.position }.joinToString(SOURCE_JOIN) { it.text }
        SummaryPlan(rawSource) { text ->
          writes.saveRegenerated(snippet.id, text, sources).toJobResult()
        }
      }
    }

  private suspend fun execute(chat: Chat, speakers: SummarySpeakers, plan: SummaryPlan): SummaryJobResult =
    when (val reply = requester.request(chat, speakers, settings.current(), plan.rawSource)) {
      is SummaryReply.Failed -> SummaryJobResult.Failed(reply.failure)
      is SummaryReply.Text -> if (chats.chat(chat.id).first() == null) {
        SummaryJobResult.ChatGone
      } else {
        plan.commit(reply.text)
      }
    }
}

private fun SnippetSaveResult.toJobResult(): SummaryJobResult = when (this) {
  is SnippetSaveResult.Saved -> SummaryJobResult.Saved
  SnippetSaveResult.InvalidSources -> SummaryJobResult.Skipped
  SnippetSaveResult.StorageFull -> SummaryJobResult.Failed(SummaryFailure.StorageFull)
  SnippetSaveResult.Failed -> SummaryJobResult.Failed(SummaryFailure.Failed)
}

private fun SnippetWriteResult.toJobResult(): SummaryJobResult = when (this) {
  SnippetWriteResult.Saved -> SummaryJobResult.Saved
  SnippetWriteResult.Gone -> SummaryJobResult.Skipped
  SnippetWriteResult.StorageFull -> SummaryJobResult.Failed(SummaryFailure.StorageFull)
  SnippetWriteResult.Failed -> SummaryJobResult.Failed(SummaryFailure.Failed)
}
