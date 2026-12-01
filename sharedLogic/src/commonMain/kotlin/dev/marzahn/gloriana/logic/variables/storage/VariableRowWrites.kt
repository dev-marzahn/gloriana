package dev.marzahn.gloriana.logic.variables.storage

import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.KEYS_PER_QUERY
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import dev.marzahn.gloriana.logic.variables.VariableChange
import dev.marzahn.gloriana.logic.variables.VariableWrite
import dev.marzahn.gloriana.logic.variables.VariableWrites
import dev.marzahn.gloriana.logic.variables.Variables
import dev.marzahn.gloriana.logic.variables.appliedTo
import kotlin.uuid.Uuid

internal suspend fun VariableDao.inChat(chatId: Uuid): Variables =
  Variables(chat = chat(chatId).byName(), global = global().byName())

internal fun List<VariableRow>.byName(): Map<String, String> = associate { it.name to it.value }

internal class VariableRowWrites(
  private val database: GlorianaDatabase,
  private val dao: VariableDao,
  private val chats: ChatLookup,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
) {
  suspend fun replay(chatId: Uuid, changes: List<VariableChange>): Boolean = database.writeTransaction {
    write(chatId, changes.appliedTo(dao.inChat(chatId)))
  }

  suspend fun write(chatId: Uuid, writes: VariableWrites): Boolean = database.writeTransaction {
    chats.exists(chatId).also { chatStored ->
      if (chatStored) {
        val now = clock.now()
        chatScope(chatId).write(writes.chat, now)
        globalScope.write(writes.global, now)
      }
    }
  }

  private fun chatScope(chatId: Uuid) = VariableScope(
    entityType = ChatVariablesEntityType,
    stored = { dao.chat(chatId) },
    row = { id, name, value, updatedAt -> ChatVariableEntity(id, chatId, name, value, updatedAt) },
    upsert = dao::upsertChat,
    delete = dao::deleteChat,
  )

  private val globalScope = VariableScope(
    entityType = GlobalVariablesEntityType,
    stored = dao::global,
    row = ::GlobalVariableEntity,
    upsert = dao::upsertGlobal,
    delete = dao::deleteGlobal,
  )

  private inner class VariableScope<R : VariableRow>(
    val entityType: EntityType,
    val stored: suspend () -> List<R>,
    val row: (id: Uuid, name: String, value: String, updatedAt: Long) -> R,
    val upsert: suspend (List<R>) -> Unit,
    val delete: suspend (List<Uuid>) -> Unit,
  ) {
    suspend fun write(writes: Map<String, VariableWrite>, now: Long) {
      if (writes.isEmpty()) return
      val previous = stored().associateBy { it.name }
      val removed = writes.filterValues { it == VariableWrite.Removed }.keys.mapNotNull { previous[it]?.id }
      removed.chunked(KEYS_PER_QUERY).forEach { delete(it) }
      tombstones.record(entityType, *removed.map(RowKey::Row).toTypedArray())
      upsert(
        writes.mapNotNull { (name, write) ->
          val before = previous[name]
          when {
            write !is VariableWrite.Set || before?.value == write.value -> null
            else -> row(before?.id ?: ids.newId(), name, write.value, clock.updatedAt(before?.updatedAt, now))
          }
        },
      )
    }
  }
}
