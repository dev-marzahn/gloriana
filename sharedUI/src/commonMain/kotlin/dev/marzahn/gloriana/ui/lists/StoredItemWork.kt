package dev.marzahn.gloriana.ui.lists

import dev.marzahn.gloriana.ui.state.KeyedSessions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

interface HoldsItemWork<S> {
  val work: ItemWork

  val canActOnStored: Boolean

  fun withWork(work: ItemWork): S
}

interface ItemWorkSessions {
  val rowWork: Flow<Map<Uuid, ItemWork>>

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
  override val rowWork: Flow<Map<Uuid, ItemWork>> = sessions.held.map { all ->
    all.entries.mapNotNull { (key, session) ->
      keys.idOf(key)?.takeUnless { session.work.holdsNothing }?.let { id -> id to session.work }
    }.toMap()
  }.distinctUntilChanged()

  override fun <R : Any> claimWork(
    id: Uuid,
    change: (work: ItemWork, canAct: Boolean) -> Pair<ItemWork, R>?,
  ): R? = sessions.cell(keys.keyOf(id)).claim { session ->
    change(session.work, session.canActOnStored)?.let { (work, result) -> session.withWork(work) to result }
  }

  override fun deleted(id: Uuid) = sessions.whileHeld(keys.keyOf(id)) { it.withWork(ItemWork()) }

  override fun closed(id: Uuid) = workClosed(keys.keyOf(id))

  override fun closedExcept(open: Set<Uuid>) =
    sessions.held.value.keys.filter { key -> keys.idOf(key)?.let { it !in open } == true }.forEach(::workClosed)

  private fun workClosed(key: K) = sessions.whileHeld(key) { it.withWork(it.work.closed()) }
}
