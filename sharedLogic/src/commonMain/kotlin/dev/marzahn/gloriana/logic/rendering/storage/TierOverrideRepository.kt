package dev.marzahn.gloriana.logic.rendering.storage

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class TierOverrideRepository internal constructor(
  private val database: GlorianaDatabase,
  private val dao: RenderingStorageDao,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
) {
  fun observeChatOverride(chatId: Uuid): Flow<RenderingTier?> = dao.observeChatTierOverride(chatId).map { it?.tier }

  suspend fun chatOverride(chatId: Uuid): RenderingTier? = dao.findChatTierOverride(chatId)?.tier

  suspend fun setChatOverride(chatId: Uuid, tier: RenderingTier?) {
    if (tier == null) {
      database.writeTransaction {
        dao.findChatTierOverride(chatId)?.let { existing ->
          dao.deleteChatTierOverride(existing.id)
          tombstones.record(ChatTierOverridesEntityType, RowKey.Row(existing.id))
        }
      }
    } else {
      database.upsertByKey(
        ids = ids,
        clock = clock,
        find = { dao.findChatTierOverride(chatId) },
        build = { id, updatedAt -> ChatTierOverrideEntity(id, chatId, tier, updatedAt) },
        upsert = { dao.upsertChatTierOverride(it) },
      )
    }
  }

  fun observeMessageOverrides(chatId: Uuid): Flow<Map<Uuid, RenderingTier>> =
    dao.observeMessageTierOverrides(chatId).map { rows -> rows.associate { it.messageId to it.tier } }

  suspend fun messageOverride(messageId: Uuid): RenderingTier? = dao.findMessageTierOverride(messageId)?.tier

  suspend fun messageOverrides(chatId: Uuid): Map<Uuid, RenderingTier> =
    dao.messageTierOverridesOfChat(chatId).associate { it.messageId to it.tier }

  suspend fun setMessageOverride(chatId: Uuid, messageId: Uuid, tier: RenderingTier?) {
    if (tier == null) {
      database.writeTransaction {
        dao.findMessageTierOverride(messageId)?.let { existing ->
          dao.deleteMessageTierOverride(existing.id)
          tombstones.record(MessageTierOverridesEntityType, RowKey.Row(existing.id))
        }
      }
    } else {
      database.upsertByKey(
        ids = ids,
        clock = clock,
        find = { dao.findMessageTierOverride(messageId) },
        build = { id, updatedAt -> MessageTierOverrideEntity(id, chatId, messageId, tier, updatedAt) },
        upsert = { dao.upsertMessageTierOverride(it) },
      )
    }
  }
}
