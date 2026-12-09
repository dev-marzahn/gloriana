package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.KEYS_PER_QUERY
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class RegexSetRepository internal constructor(
  private val database: GlorianaDatabase,
  private val dao: RegexSetDao,
  private val chats: ChatLookup,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
) {
  fun observeAll(): Flow<List<RegexSet>> = dao.observeAll().map { rows -> rows.map(RegexSetRows::toRegexSet) }

  suspend fun all(): List<RegexSet> = dao.all().map(RegexSetRows::toRegexSet)

  suspend fun find(id: Uuid): RegexSet? = dao.find(id)?.toRegexSet()

  fun observeForChat(chatId: Uuid): Flow<List<RegexSet>> =
    dao.observeForChat(chatId).map { rows -> rows.map(RegexSetRows::toRegexSet) }

  suspend fun forChat(chatId: Uuid): List<RegexSet> = dao.forChat(chatId).map(RegexSetRows::toRegexSet)

  suspend fun save(set: RegexSet) {
    database.writeTransaction {
      val taken = set.scripts.map(RegexScript::id).chunked(KEYS_PER_QUERY).flatMap { ids ->
        dao.scriptIdsOfOtherSets(set.id, ids)
      }
      require(taken.isEmpty()) { "Scripts belong to another Regex set: $taken" }
      val now = clock.now()
      val previous = dao.findSet(set.id)
      val position = previous?.position ?: dao.nextPosition()
      val updatedAt = clock.updatedAt(previous?.updatedAt, now)
      dao.upsertSet(RegexSetEntity(set.id, set.name, position, updatedAt))
      syncScripts(set, dao.scriptsOf(set.id), now)
    }
  }

  suspend fun attachToChat(chatId: Uuid, setId: Uuid): Boolean = database.writeTransaction {
    if (!chats.exists(chatId) || dao.findSet(setId) == null) return@writeTransaction false
    val existing = dao.attachmentsOfChat(chatId)
    if (existing.any { it.setId == setId }) return@writeTransaction true
    val now = clock.now()
    dao.upsertAttachment(ChatRegexSetEntity(chatId, setId, existing.nextAttachedAt(now), now))
    true
  }

  suspend fun detachFromChat(chatId: Uuid, setId: Uuid): Boolean = database.writeTransaction {
    val existing = dao.attachmentsOfChat(chatId).firstOrNull { it.setId == setId } ?: return@writeTransaction false
    dao.deleteAttachment(chatId, existing.setId)
    tombstones.record(ChatRegexSetsEntityType, RowKey.JoinRow(chatId, setId))
    true
  }

  suspend fun setChatSets(chatId: Uuid, setIds: List<Uuid>): Boolean = database.writeTransaction {
    if (!chats.exists(chatId)) return@writeTransaction false
    val wantedOrder = setIds.distinct()
    if (wantedOrder.any { dao.findSet(it) == null }) return@writeTransaction false
    val existing = dao.attachmentsOfChat(chatId)
    if (existing.map(ChatRegexSetEntity::setId) == wantedOrder) return@writeTransaction true
    val existingBySet = existing.associateBy(ChatRegexSetEntity::setId)
    val wantedSet = wantedOrder.toSet()
    val removed = existing.filterNot { it.setId in wantedSet }
    removed.forEach { dao.deleteAttachment(chatId, it.setId) }
    tombstones.record(
      ChatRegexSetsEntityType,
      *removed.map { RowKey.JoinRow(chatId, it.setId) }.toTypedArray(),
    )
    val now = clock.now()
    var lastAttachedAt = Long.MIN_VALUE
    wantedOrder.forEach { setId ->
      val previous = existingBySet[setId]
      if (previous != null && previous.attachedAt > lastAttachedAt) {
        lastAttachedAt = previous.attachedAt
      } else {
        val nextAt = maxOf(now, if (lastAttachedAt == Long.MIN_VALUE) now else lastAttachedAt + 1)
        dao.upsertAttachment(
          ChatRegexSetEntity(
            chatId = chatId,
            setId = setId,
            attachedAt = nextAt,
            updatedAt = clock.updatedAt(previous?.updatedAt, now),
          ),
        )
        lastAttachedAt = nextAt
      }
    }
    true
  }

  suspend fun delete(id: Uuid): Boolean = database.writeTransaction {
    val existing = dao.find(id) ?: return@writeTransaction false
    val attachments = dao.attachmentsOfSet(id)
    dao.deleteAttachmentsOfSet(id)
    tombstones.record(
      ChatRegexSetsEntityType,
      *attachments.map { RowKey.JoinRow(it.chatId, it.setId) }.toTypedArray(),
    )
    dao.deleteScriptsOf(id)
    tombstones.record(
      RegexSetScriptsEntityType,
      *existing.scripts.map { RowKey.Row(it.script.id) }.toTypedArray(),
    )
    dao.deleteSet(id)
    tombstones.record(RegexSetsEntityType, RowKey.Row(id))
    true
  }

  private suspend fun syncScripts(set: RegexSet, previous: List<RegexScriptEntity>, now: Long) {
    val keptIds = set.scripts.mapTo(HashSet(), RegexScript::id)
    val removedIds = previous.map { it.script.id }.filterNot(keptIds::contains)
    removedIds.chunked(KEYS_PER_QUERY).forEach { chunk ->
      dao.deleteScripts(chunk)
      tombstones.record(RegexSetScriptsEntityType, *chunk.map(RowKey::Row).toTypedArray())
    }
    val previousById = previous.associateBy { it.script.id }
    val changed = set.scripts.mapIndexedNotNull { index, script ->
      val before = previousById[script.id]
      if (before != null && before.position == index.toLong() && before.script == script) {
        null
      } else {
        RegexScriptEntity(script, set.id, index.toLong(), clock.updatedAt(before?.updatedAt, now))
      }
    }
    if (changed.isNotEmpty()) dao.upsertScripts(changed)
  }
}

private fun List<ChatRegexSetEntity>.nextAttachedAt(now: Long): Long =
  maxOf(now, (maxOfOrNull(ChatRegexSetEntity::attachedAt) ?: Long.MIN_VALUE) + 1)
