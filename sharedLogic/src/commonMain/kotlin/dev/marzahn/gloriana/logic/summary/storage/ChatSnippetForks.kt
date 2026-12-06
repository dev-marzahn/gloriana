package dev.marzahn.gloriana.logic.summary.storage

import dev.marzahn.gloriana.logic.storage.ChatSnippetFork
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlin.uuid.Uuid

internal class ChatSnippetForks(
  private val dao: SnippetDao,
  private val ids: IdFactory,
) : ChatSnippetFork {
  override suspend fun inForkOfChat(sourceChatId: Uuid, targetChatId: Uuid, cutoffPosition: Long, now: Long) {
    val all = dao.all(sourceChatId)
    if (all.isEmpty()) return
    val maxPositions = maxCoveredPositions(all)
    val kept = all.filter { snippet ->
      val maxPosition = maxPositions[snippet.id]
      maxPosition != null && maxPosition <= cutoffPosition
    }
    if (kept.isEmpty()) return
    val newIds = kept.associate { it.id to ids.newId() }
    kept.sortedWith(compareByDescending<SnippetEntity> { it.layer }.thenBy { it.position })
      .forEach { snippet ->
        dao.insert(
          snippet.copy(
            id = newIds.getValue(snippet.id),
            chatId = targetChatId,
            coveredBy = snippet.coveredBy?.let(newIds::get),
            updatedAt = now,
          ),
        )
      }
  }
}

internal fun maxCoveredPositions(snippets: List<SnippetEntity>): Map<Uuid, Long> {
  val childrenByParent = snippets.filter { it.coveredBy != null }.groupBy { it.coveredBy }
  val maxPositions = mutableMapOf<Uuid, Long>()
  for (snippet in snippets.sortedBy { it.layer }) {
    val maxPosition = if (snippet.layer == 0) {
      snippet.lastPosition
    } else {
      childrenByParent[snippet.id]?.mapNotNull { maxPositions[it.id] }?.maxOrNull()
    }
    if (maxPosition != null) maxPositions[snippet.id] = maxPosition
  }
  return maxPositions
}
