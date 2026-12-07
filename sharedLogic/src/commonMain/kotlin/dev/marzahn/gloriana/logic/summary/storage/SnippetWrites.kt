package dev.marzahn.gloriana.logic.summary.storage

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.storage.CoveredMessageSnapshot
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.SummaryChatMessages
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import dev.marzahn.gloriana.logic.summary.MessageRange
import dev.marzahn.gloriana.logic.summary.RegenerationSources
import dev.marzahn.gloriana.logic.summary.SnippetSaveResult
import dev.marzahn.gloriana.logic.summary.SnippetSnapshot
import dev.marzahn.gloriana.logic.summary.SnippetWriteResult
import dev.marzahn.gloriana.logic.summary.StaleCause
import dev.marzahn.gloriana.logic.summary.snapshotSnippets
import kotlin.uuid.Uuid

internal class SnippetWrites(
  private val database: GlorianaDatabase,
  private val dao: SnippetDao,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val chatMessages: SummaryChatMessages,
) {
  suspend fun saveLayer0Checked(
    chatId: Uuid,
    text: String,
    range: MessageRange,
    expectedMessages: List<CoveredMessageSnapshot>,
  ): SnippetSaveResult = insertLayer0(chatId, text, range) {
    val current = chatMessages.inRange(chatId, range.firstPosition, range.lastPosition)
    val intact = current.isNotEmpty() &&
      current.first().position == range.firstPosition &&
      current.last().position == range.lastPosition
    if (!intact) null else current != expectedMessages
  }

  suspend fun savePromotionChecked(
    chatId: Uuid,
    layer: Int,
    sourceIds: List<Uuid>,
    text: String,
    expectedSources: List<SnippetSnapshot>,
  ): SnippetSaveResult = insertPromotion(chatId, layer, sourceIds, text) { sources ->
    sources.any { it.staleMark != null } || snapshotSnippets(sources.map(SnippetEntity::toSnippet)) != expectedSources
  }

  suspend fun updateText(snippetId: Uuid, text: String): SnippetWriteResult =
    runWrite(SnippetWriteResult.StorageFull, SnippetWriteResult.Failed) {
      val snippet = dao.find(snippetId) ?: return@runWrite SnippetWriteResult.Gone
      val now = clock.now()
      dao.editText(snippetId, text, now)
      val ancestors = coveringChain(snippet.coveredBy)
      if (ancestors.isNotEmpty()) dao.markStale(ancestors, StaleCause.Changed, now)
      SnippetWriteResult.Saved
    }

  suspend fun saveRegenerated(
    snippetId: Uuid,
    text: String,
    sources: RegenerationSources,
  ): SnippetWriteResult = runWrite(SnippetWriteResult.StorageFull, SnippetWriteResult.Failed) {
    val snippet = dao.find(snippetId) ?: return@runWrite SnippetWriteResult.Gone
    val stale = when (sources) {
      is RegenerationSources.Messages ->
        chatMessages.inRange(snippet.chatId, sources.range.firstPosition, sources.range.lastPosition) !=
          sources.expected
      is RegenerationSources.Snippets ->
        snapshotSnippets(dao.sourcesOf(snippetId).map(SnippetEntity::toSnippet)) != sources.expected
    }
    val now = clock.now()
    dao.replaceRegenerated(snippetId, text, now)
    val staleIds = listOfNotNull(snippetId.takeIf { stale }) + coveringChain(snippet.coveredBy)
    if (staleIds.isNotEmpty()) dao.markStale(staleIds, StaleCause.Changed, now)
    SnippetWriteResult.Saved
  }

  suspend fun markStale(snippetId: Uuid): SnippetWriteResult =
    runWrite(SnippetWriteResult.StorageFull, SnippetWriteResult.Failed) {
      val snippet = dao.find(snippetId) ?: return@runWrite SnippetWriteResult.Gone
      val ids = listOf(snippetId) + coveringChain(snippet.coveredBy)
      dao.markStale(ids, StaleCause.Changed, clock.now())
      SnippetWriteResult.Saved
    }

  private suspend fun insertLayer0(
    chatId: Uuid,
    text: String,
    range: MessageRange,
    staleOrInvalid: suspend () -> Boolean?,
  ): SnippetSaveResult = runWrite(SnippetSaveResult.StorageFull, SnippetSaveResult.Failed) {
    val lastCovered = dao.all(chatId).lastCoveredPosition()
    if (lastCovered != null && range.firstPosition <= lastCovered) {
      return@runWrite SnippetSaveResult.InvalidSources
    }
    val effectiveStale = staleOrInvalid() ?: return@runWrite SnippetSaveResult.InvalidSources
    val updatedAt = clock.updatedAt(previous = null)
    val entity = SnippetEntity(
      id = ids.newId(),
      chatId = chatId,
      layer = 0,
      position = dao.nextPosition(chatId, layer = 0),
      text = text,
      staleMark = changedAt(updatedAt).takeIf { effectiveStale },
      edited = false,
      firstPosition = range.firstPosition,
      lastPosition = range.lastPosition,
      coveredBy = null,
      updatedAt = updatedAt,
    )
    dao.insert(entity)
    SnippetSaveResult.Saved(entity.toSnippet())
  }

  private suspend fun insertPromotion(
    chatId: Uuid,
    layer: Int,
    sourceIds: List<Uuid>,
    text: String,
    isStale: (List<SnippetEntity>) -> Boolean,
  ): SnippetSaveResult {
    if (layer <= 0 || sourceIds.isEmpty() || sourceIds.toSet().size != sourceIds.size) {
      return SnippetSaveResult.InvalidSources
    }
    return runWrite(SnippetSaveResult.StorageFull, SnippetSaveResult.Failed) {
      val sources = dao.findAll(sourceIds)
      val valid = sources.size == sourceIds.size &&
        sources.all { it.chatId == chatId && it.layer == layer - 1 && it.coveredBy == null }
      if (!valid) return@runWrite SnippetSaveResult.InvalidSources
      val now = clock.now()
      val updatedAt = clock.updatedAt(previous = null, now = now)
      val entity = SnippetEntity(
        id = ids.newId(),
        chatId = chatId,
        layer = layer,
        position = dao.nextPosition(chatId, layer),
        text = text,
        staleMark = changedAt(updatedAt).takeIf { isStale(sources) },
        edited = false,
        firstPosition = null,
        lastPosition = null,
        coveredBy = null,
        updatedAt = updatedAt,
      )
      dao.insert(entity)
      dao.setCoveredBy(sourceIds, coveredBy = entity.id, now = now)
      SnippetSaveResult.Saved(entity.toSnippet())
    }
  }

  private suspend fun <T> runWrite(storageFull: T, failed: T, block: suspend () -> T): T =
    failingAs({ if (it.isStorageFull()) storageFull else failed }) {
      database.writeTransaction(block)
    }

  private suspend fun coveringChain(start: Uuid?): List<Uuid> {
    val ids = mutableListOf<Uuid>()
    var next = start
    while (next != null) {
      val row = dao.find(next) ?: break
      ids.add(row.id)
      next = row.coveredBy
    }
    return ids
  }
}

private fun changedAt(markedAt: Long) = StaleMark(StaleCause.Changed, markedAt)
