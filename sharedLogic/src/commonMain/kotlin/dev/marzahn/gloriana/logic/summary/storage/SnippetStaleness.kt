package dev.marzahn.gloriana.logic.summary.storage

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.KEYS_PER_QUERY
import dev.marzahn.gloriana.logic.storage.MessageSnippetChanges
import dev.marzahn.gloriana.logic.storage.RecalledSnippetsUndo
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal class SnippetStaleness(
  private val database: GlorianaDatabase,
  private val dao: SnippetDao,
  private val clock: UpdatedAtClock,
) : MessageSnippetChanges {
  override suspend fun onMessagesChanged(chatId: Uuid, positions: List<Long>) {
    if (positions.isEmpty()) return
    val covering = dao.layer0Overlapping(chatId, positions.min(), positions.max())
      .filter { snippet ->
        val range = snippet.layer0Range()
        positions.any { it in range.firstPosition..range.lastPosition }
      }
    val affected = collectWithAncestors(covering)
    if (affected.isNotEmpty()) {
      val now = clock.now()
      affected.chunked(KEYS_PER_QUERY).forEach { chunk -> dao.markStale(chunk, now) }
    }
  }

  override suspend fun onRecall(
    chatId: Uuid,
    recalledFrom: Long,
    lastLeftPosition: Long?,
  ): RecalledSnippetsUndo {
    val plan = planRecall(dao.all(chatId), recalledFrom, lastLeftPosition)
    return if (plan.removed.isEmpty() && plan.staled.isEmpty()) {
      RecalledSnippetsUndo {}
    } else {
      val recallUpdatedAt = applyRecall(plan, lastLeftPosition)
      RecalledSnippetsUndo { restoreRecall(plan, recallUpdatedAt) }
    }
  }

  private suspend fun collectWithAncestors(starts: List<SnippetEntity>): Set<Uuid> {
    val affected = linkedSetOf<Uuid>()
    for (start in starts) {
      var current: SnippetEntity? = start
      while (current != null && affected.add(current.id)) {
        current = current.coveredBy?.let { dao.find(it) }
      }
    }
    return affected
  }

  private suspend fun applyRecall(plan: RecallPlan, lastLeftPosition: Long?): Map<Uuid, Long> {
    val now = clock.now()
    plan.removed.map { it.id }.chunked(KEYS_PER_QUERY).forEach { chunk ->
      dao.tombstone(chunk, now)
      dao.delete(chunk)
    }
    val clamped = lastLeftPosition?.let { limit ->
      plan.staled.filter { it.layer == 0 && limit < it.layer0Range().lastPosition }.map { it.id to limit }
    }.orEmpty()
    val clampedIds = clamped.map { it.first }.toSet()
    plan.staled.filterNot { it.id in clampedIds }.map { it.id }.chunked(KEYS_PER_QUERY).forEach { chunk ->
      dao.markStale(chunk, now)
    }
    clamped.forEach { (id, limit) -> dao.markStaleAndClamp(id, limit, now) }
    return plan.staled.map { it.id }.chunked(KEYS_PER_QUERY)
      .flatMap { chunk -> dao.findAll(chunk) }
      .associate { it.id to it.updatedAt }
  }

  private suspend fun restoreRecall(plan: RecallPlan, recallUpdatedAt: Map<Uuid, Long>) {
    val now = clock.now()
    if (plan.removed.isNotEmpty()) {
      dao.insertAll(plan.removed.map { it.copy(updatedAt = clock.updatedAt(previous = it.updatedAt, now = now)) })
      val tombstones = database.tombstoneDao()
      plan.removed.map { RowKey.Row(it.id) }.chunked(KEYS_PER_QUERY).forEach { chunk ->
        tombstones.drop(SNIPPETS_TABLE, chunk)
      }
    }
    plan.staled.forEach { original ->
      dao.restoreKeepingLaterStaleness(
        id = original.id,
        stale = original.stale,
        lastPosition = original.lastPosition,
        changedAfter = recallUpdatedAt.getValue(original.id),
        now = now,
      )
    }
  }
}

private data class RecallPlan(val removed: List<SnippetEntity>, val staled: List<SnippetEntity>)

private enum class RecallStatus { Removed, Staled, Untouched }

private fun planRecall(
  snippets: List<SnippetEntity>,
  recalledFrom: Long,
  lastLeftPosition: Long?,
): RecallPlan {
  val byLayer = snippets.groupBy { it.layer }
  val sourcesByParent = snippets.filter { it.coveredBy != null }.groupBy { it.coveredBy }
  val statuses = byLayer.keys.sorted().fold(emptyMap<Uuid, RecallStatus>()) { known, layer ->
    known + byLayer.getValue(layer).associate { snippet ->
      val status = if (layer == 0) {
        classifyLayer0(snippet, recalledFrom, lastLeftPosition)
      } else {
        classifyDeeper(sourcesByParent[snippet.id].orEmpty(), known)
      }
      snippet.id to status
    }
  }
  return RecallPlan(
    removed = snippets.filter { statuses[it.id] == RecallStatus.Removed },
    staled = snippets.filter { statuses[it.id] == RecallStatus.Staled },
  )
}

private fun classifyLayer0(
  snippet: SnippetEntity,
  recalledFrom: Long,
  lastLeftPosition: Long?,
): RecallStatus {
  val range = snippet.layer0Range()
  return when {
    range.firstPosition >= recalledFrom || lastLeftPosition == null || lastLeftPosition < range.firstPosition ->
      RecallStatus.Removed
    range.lastPosition >= recalledFrom -> RecallStatus.Staled
    else -> RecallStatus.Untouched
  }
}

private fun classifyDeeper(
  sources: List<SnippetEntity>,
  statuses: Map<Uuid, RecallStatus>,
): RecallStatus = when {
  sources.isNotEmpty() && sources.all { statuses[it.id] == RecallStatus.Removed } -> RecallStatus.Removed
  sources.any { statuses[it.id] == RecallStatus.Removed || statuses[it.id] == RecallStatus.Staled } ->
    RecallStatus.Staled
  else -> RecallStatus.Untouched
}
