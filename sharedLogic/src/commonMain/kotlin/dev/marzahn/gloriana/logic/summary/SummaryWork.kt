package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.storage.CoveredMessageSnapshot
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlin.uuid.Uuid

private const val TOKEN_CUT_FLOOR = 2

internal data class SnippetSnapshot(val id: Uuid, val text: String, val stale: Boolean, val edited: Boolean)

internal sealed interface RegenerationSources {
  data class Messages(val range: MessageRange, val expected: List<CoveredMessageSnapshot>) : RegenerationSources

  data class Snippets(val expected: List<SnippetSnapshot>) : RegenerationSources
}

internal sealed interface DueSummaryWork {
  data class Cut(val range: MessageRange, val counted: List<ChatMessage>, val snapshot: List<CoveredMessageSnapshot>) :
    DueSummaryWork

  data class Promotion(val targetLayer: Int, val sources: List<Snippet>, val snapshot: List<SnippetSnapshot>) :
    DueSummaryWork
}

internal suspend fun isCutDueByTokens(
  countedSize: Int,
  settings: SummarySettings,
  windowTokens: suspend () -> Int,
): Boolean {
  val tokenLimit = settings.verbatimTokens ?: return false
  return countedSize >= settings.snippetMessages + TOKEN_CUT_FLOOR && windowTokens() > tokenLimit
}

internal suspend fun summaryCountdown(
  window: VerbatimWindow,
  settings: SummarySettings,
  snippetCount: Int,
  windowTokens: TokenCount?,
): SummaryCountdown {
  val threshold = settings.cutThreshold
  val dueByCount = window.countedSize >= threshold
  val tokenLimit = settings.verbatimTokens
  val dueByTokens = !dueByCount && windowTokens != null &&
    isCutDueByTokens(window.countedSize, settings) { windowTokens.tokens }
  val tokensUntilCut = if (tokenLimit != null && windowTokens != null) {
    TokenCount((tokenLimit - windowTokens.tokens).coerceAtLeast(0), windowTokens.kind)
  } else {
    null
  }
  return SummaryCountdown(
    countedMessages = window.countedSize,
    threshold = threshold,
    messagesUntilCut = (threshold - window.countedSize).coerceAtLeast(0),
    tokenLimit = tokenLimit,
    tokensUntilCut = tokensUntilCut,
    cutDue = dueByCount || dueByTokens,
    snippetCount = snippetCount,
    lastCoveredPosition = window.lastCoveredPosition,
  )
}

internal suspend fun dueCut(
  window: VerbatimWindow,
  settings: SummarySettings,
  windowTokens: suspend () -> Int,
): DueSummaryWork.Cut? {
  val counted = window.countedMessages
  val dueByCount = counted.size >= settings.cutThreshold
  val dueByTokens = !dueByCount && isCutDueByTokens(counted.size, settings, windowTokens)
  if (!dueByCount && !dueByTokens) return null
  val batch = counted.take(settings.snippetMessages)
  val firstPosition = window.messages.first().position
  val lastPosition = batch.last().position
  val range = MessageRange(firstPosition, lastPosition)
  return DueSummaryWork.Cut(range, batch, snapshotMessages(window.messages, range))
}

internal fun duePromotion(uncovered: List<Snippet>, settings: SummarySettings): DueSummaryWork.Promotion? {
  if (settings.layers <= 1) return null
  val byLayer = uncovered.groupBy { it.layer }
  return (0 until settings.layers - 1).firstNotNullOfOrNull { layer ->
    val inLayer = byLayer[layer].orEmpty().sortedBy { it.position }
    if (inLayer.size >= settings.layerSize) {
      val sources = inLayer.take(settings.promoted)
      DueSummaryWork.Promotion(layer + 1, sources, snapshotSnippets(sources))
    } else {
      null
    }
  }
}

internal fun snapshotMessages(messages: List<ChatMessage>, range: MessageRange): List<CoveredMessageSnapshot> = messages
  .filter { it.position in range.firstPosition..range.lastPosition }
  .map { CoveredMessageSnapshot(it.id, it.position, it.hidden, it.shown.index, it.shown.text) }

internal fun snapshotSnippets(snippets: List<Snippet>): List<SnippetSnapshot> =
  snippets.sortedBy { it.position }.map { SnippetSnapshot(it.id, it.text, it.stale, it.edited) }
