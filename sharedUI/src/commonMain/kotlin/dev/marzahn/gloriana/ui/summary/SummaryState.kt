package dev.marzahn.gloriana.ui.summary

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.summary.MessageRange
import dev.marzahn.gloriana.logic.summary.Snippet
import dev.marzahn.gloriana.logic.summary.StaleCause
import dev.marzahn.gloriana.logic.summary.SummaryCountdown
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.ui.state.SaveFailure
import kotlin.uuid.Uuid

sealed interface SummaryUiState {
  data object Loading : SummaryUiState

  data object Gone : SummaryUiState

  data object CouldNotLoad : SummaryUiState

  data class Shown(val page: SummaryPage) : SummaryUiState
}

data class DisplayRange(val first: Int, val last: Int) {
  val isSingle: Boolean get() = first == last
}

data class SummarySnippet(
  val id: Uuid,
  val layer: Int,
  val position: Long,
  val text: String,
  val staleCause: StaleCause?,
  val edited: Boolean,
  val range: DisplayRange?,
  val hiddenCount: Int,
  val sources: List<SummarySnippet>,
)

data class SummaryLayer(val layer: Int, val snippets: List<SummarySnippet>)

data class PresetLeftOut(val presetId: Uuid, val presetName: String, val snippetCount: Int)

data class SnippetEdit(
  val snippetId: Uuid,
  val savedText: String,
  val typed: String,
  val emptyError: Boolean = false,
  val saving: Boolean = false,
  val saveError: SaveFailure? = null,
  val gone: Boolean = false,
) {
  val changed: Boolean get() = typed != savedText
}

sealed interface AfterDiscard {
  data object CloseEdit : AfterDiscard

  data class StartEdit(val snippetId: Uuid) : AfterDiscard

  data class Regenerate(val snippetId: Uuid) : AfterDiscard
}

sealed interface SummaryConfirm {
  data class DiscardEdit(val after: AfterDiscard) : SummaryConfirm

  data class RegenerateEdited(val snippetId: Uuid, val range: DisplayRange?) : SummaryConfirm
}

data class SummaryPage(
  val chatId: Uuid,
  val readOnly: Boolean,
  val snippetMessages: Int,
  val countdown: SummaryCountdown,
  val running: Boolean,
  val regeneratingId: Uuid?,
  val chatFailure: SummaryFailure?,
  val presetLeftOut: PresetLeftOut?,
  val keptLogs: Set<Uuid>,
  val layers: List<SummaryLayer>,
  val edit: SnippetEdit?,
  val regenerationFailures: Map<Uuid, SummaryFailure>,
  val confirm: SummaryConfirm?,
) {
  val hasSnippets: Boolean get() = layers.isNotEmpty()
}

internal class SummaryActions(
  val onBack: () -> Unit,
  val onOpenSettings: () -> Unit,
  val onOpenPreset: (Uuid) -> Unit,
  val onOpenLog: (Uuid) -> Unit,
  val onIntent: (SummaryIntent) -> Unit,
)

internal fun SummaryPage.findSnippet(id: Uuid): SummarySnippet? =
  layers.firstNotNullOfOrNull { it.snippets.findById(id) }

private fun List<SummarySnippet>.findById(id: Uuid): SummarySnippet? =
  firstNotNullOfOrNull { item -> item.takeIf { it.id == id } ?: item.sources.findById(id) }

private class BuiltSnippet(val rawRange: MessageRange?, val node: SummarySnippet)

internal fun buildSummaryLayers(snippets: List<Snippet>, messages: List<ChatMessage>): List<SummaryLayer> {
  if (snippets.isEmpty()) return emptyList()
  val byParent = snippets.groupBy { it.coveredBy }
  val allPositions = messages.map { it.position }
  val hiddenPositions = messages.filter { it.hidden }.map { it.position }

  fun buildNode(snippet: Snippet): BuiltSnippet {
    val children = byParent[snippet.id].orEmpty().sortedBy { it.position }.map(::buildNode)
    val rawRange = snippet.messageRange ?: spanOf(children.mapNotNull { it.rawRange })
    val hiddenCount = rawRange?.let { range ->
      hiddenPositions.count { it in range.firstPosition..range.lastPosition }
    } ?: 0
    val displayRange = rawRange?.let { displayRangeOf(it, allPositions) }
    return BuiltSnippet(
      rawRange = rawRange,
      node = SummarySnippet(
        id = snippet.id,
        layer = snippet.layer,
        position = snippet.position,
        text = snippet.text,
        staleCause = snippet.staleCause,
        edited = snippet.edited,
        range = displayRange,
        hiddenCount = hiddenCount,
        sources = children.map { it.node },
      ),
    )
  }

  return byParent[null].orEmpty()
    .map { buildNode(it).node }
    .groupBy { it.layer }
    .entries
    .sortedByDescending { it.key }
    .map { (layer, nodes) -> SummaryLayer(layer, nodes.sortedBy { it.position }) }
}

private fun displayRangeOf(raw: MessageRange, positions: List<Long>): DisplayRange? {
  val inRange = positions.count { it in raw.firstPosition..raw.lastPosition }
  if (inRange == 0) return null
  val first = positions.count { it < raw.firstPosition } + 1
  val last = positions.count { it <= raw.lastPosition }
  return DisplayRange(first, last)
}

private fun spanOf(ranges: List<MessageRange>): MessageRange? {
  if (ranges.isEmpty()) return null
  return MessageRange(ranges.minOf { it.firstPosition }, ranges.maxOf { it.lastPosition })
}
