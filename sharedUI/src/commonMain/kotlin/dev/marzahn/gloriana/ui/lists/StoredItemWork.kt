package dev.marzahn.gloriana.ui.lists

import dev.marzahn.gloriana.ui.state.KeyedSessions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

interface HoldsItemWork<S> {
  val work: ItemWork

  val canActOnStored: Boolean

  val storedActionsShown: Boolean get() = true

  fun withWork(work: ItemWork): S
}

data class RowWork(val work: ItemWork = ItemWork(), val storedActionsShown: Boolean = true) {
  val isPlainRow: Boolean get() = work.holdsNothing && storedActionsShown
}

interface ItemWorkSessions {
  val rowWork: Flow<Map<Uuid, RowWork>>

  fun <R : Any> claimWork(id: Uuid, change: (work: ItemWork, canAct: Boolean) -> Pair<ItemWork, R>?): R?

  fun deleted(id: Uuid)

  fun closed(id: Uuid)

  fun closedExcept(open: Set<Uuid>)
}

class StoredKeys<K>(val keyOf: (Uuid) -> K, val idOf: (K) -> Uuid?) {
  companion object {
    val ById = StoredKeys<Uuid>({ it }, { it })
  }
}

class KeyedItemWork<K, S : HoldsItemWork<S>>(
  private val sessions: KeyedSessions<K, S>,
  private val keys: StoredKeys<K>,
) : ItemWorkSessions {
  override val rowWork: Flow<Map<Uuid, RowWork>> = sessions.held.map { all ->
    all.entries.mapNotNull { (key, session) ->
      val row = RowWork(session.work, session.storedActionsShown)
      keys.idOf(key)?.takeUnless { row.isPlainRow }?.let { id -> id to row }
    }.toMap()
  }.distinctUntilChanged()

  override fun <R : Any> claimWork(
    id: Uuid,
    change: (work: ItemWork, canAct: Boolean) -> Pair<ItemWork, R>?,
  ): R? = sessions.cell(keys.keyOf(id)).claim { session ->
    change(session.work, session.canActOnStored)?.let { (work, result) -> session.withWork(work) to result }
  }

  override fun deleted(id: Uuid) = sessions.forget(keys.keyOf(id))

  override fun closed(id: Uuid) = workClosed(keys.keyOf(id))

  override fun closedExcept(open: Set<Uuid>) =
    sessions.held.value.keys.filter { key -> keys.idOf(key)?.let { it !in open } == true }.forEach(::workClosed)

  private fun workClosed(key: K) = sessions.whileHeld(key) { it.withWork(it.work.closed()) }
}
