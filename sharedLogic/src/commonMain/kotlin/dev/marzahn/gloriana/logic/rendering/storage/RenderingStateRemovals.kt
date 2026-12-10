package dev.marzahn.gloriana.logic.rendering.storage

import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.KEYS_PER_QUERY
import dev.marzahn.gloriana.logic.storage.RecalledRenderingUndo
import dev.marzahn.gloriana.logic.storage.RenderingStateRemoval
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal class RenderingStateRemovals(
  private val database: GlorianaDatabase,
  private val dao: RenderingStorageDao,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
) : RenderingStateRemoval {
  override suspend fun inDeleteOfChat(chatId: Uuid) {
    removeRows(listOfNotNull(dao.findChatTierOverride(chatId)), ChatTierOverridesEntityType) { ids ->
      ids.forEach { dao.deleteChatTierOverride(it) }
    }
    removeRows(dao.messageTierOverridesOfChat(chatId), MessageTierOverridesEntityType) { ids ->
      dao.deleteMessageTierOverrides(ids)
    }
    removeRows(listOfNotNull(dao.findChatScriptsAllowed(chatId)), ChatScriptsAllowedEntityType) { ids ->
      ids.forEach { dao.deleteChatScriptsAllowed(it) }
    }
    removeRows(dao.blockStatesOfChat(chatId), ChatBlockStatesEntityType) {
      dao.deleteBlockStatesOfChat(chatId)
    }
  }

  override suspend fun inDeleteOfMessages(messageIds: List<Uuid>) {
    removeMessageOverrides(messageIds)
  }

  override suspend fun inRecallOfMessages(messageIds: List<Uuid>): RecalledRenderingUndo {
    val removed = removeMessageOverrides(messageIds)
    if (removed.isEmpty()) return RecalledRenderingUndo {}
    return RecalledRenderingUndo {
      val now = clock.now()
      dao.upsertMessageTierOverrides(removed.map { it.copy(updatedAt = clock.updatedAt(it.updatedAt, now)) })
      val tombstoneDao = database.tombstoneDao()
      removed.map { RowKey.Row(it.id) }.chunked(KEYS_PER_QUERY).forEach { chunk ->
        tombstoneDao.drop(MESSAGE_TIER_OVERRIDES_TABLE, chunk)
      }
    }
  }

  private suspend fun removeMessageOverrides(messageIds: List<Uuid>): List<MessageTierOverrideEntity> {
    val rows = messageIds.chunked(KEYS_PER_QUERY).flatMap { dao.messageTierOverridesForMessages(it) }
    removeRows(rows, MessageTierOverridesEntityType) { ids -> dao.deleteMessageTierOverrides(ids) }
    return rows
  }

  private suspend fun <R : RenderingStateRow> removeRows(
    rows: List<R>,
    entityType: EntityType,
    delete: suspend (List<Uuid>) -> Unit,
  ) {
    if (rows.isEmpty()) return
    val rowIds = rows.map { it.id }
    rowIds.chunked(KEYS_PER_QUERY).forEach { delete(it) }
    tombstones.record(entityType, *rowIds.map(RowKey::Row).toTypedArray())
  }
}
