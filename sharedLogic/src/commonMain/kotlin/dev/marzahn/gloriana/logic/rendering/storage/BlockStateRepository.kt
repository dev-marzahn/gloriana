package dev.marzahn.gloriana.logic.rendering.storage

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

data class StoredBlockState(val open: Boolean, val updatedAt: Long)

class BlockStateRepository internal constructor(
  private val database: GlorianaDatabase,
  private val dao: RenderingStorageDao,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
) {
  fun observeForChat(chatId: Uuid): Flow<Map<BlockKind, Boolean>> =
    observeStored(chatId).map { states -> states.mapValues { it.value.open } }

  fun observeStored(chatId: Uuid): Flow<Map<BlockKind, StoredBlockState>> =
    dao.observeBlockStates(chatId).map { rows ->
      rows.associate { it.toBlockKind() to StoredBlockState(it.open, it.updatedAt) }
    }

  suspend fun statesForChat(chatId: Uuid): Map<BlockKind, Boolean> =
    dao.blockStatesOfChat(chatId).associate { it.toBlockKind() to it.open }

  suspend fun isOpen(chatId: Uuid, kind: BlockKind): Boolean? {
    val (kindKey, summary) = ChatBlockStateEntity.keyOf(kind)
    return dao.findBlockState(chatId, kindKey, summary)?.open
  }

  suspend fun setOpen(chatId: Uuid, kind: BlockKind, open: Boolean): Long {
    val (kindKey, summary) = ChatBlockStateEntity.keyOf(kind)
    return database.upsertByKey(
      ids = ids,
      clock = clock,
      find = { dao.findBlockState(chatId, kindKey, summary) },
      build = { id, updatedAt -> ChatBlockStateEntity(id, chatId, kindKey, summary, open, updatedAt) },
      upsert = { dao.upsertBlockState(it) },
    )
  }
}
