package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkSessions
import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.StateCell
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

internal data class ConnectionSession(val page: PageSession = PageSession(), val work: ItemWork = ItemWork()) {
  val isIdle: Boolean get() = page.isIdle && work.isIdle

  val locksForm: Boolean get() = page.activity == PageActivity.OpeningSaved || work.activity is ItemActivity.Deleting

  val holdsNothing: Boolean get() = page == PageSession() && work.holdsNothing
}

class ConnectionSessions : ItemWorkSessions {
  private val sessions = KeyedSessions<Uuid, ConnectionSession>({ ConnectionSession() }) { _, session ->
    session.holdsNothing
  }

  val heldWork: Flow<Map<Uuid, ItemWork>> = sessions.held.map { all ->
    all.mapValues { (_, session) -> session.work }.filterValues { !it.holdsNothing }
  }.distinctUntilChanged()

  internal fun session(id: Uuid): Flow<ConnectionSession> = sessions.session(id)

  internal fun cell(id: Uuid): StateCell<ConnectionSession> = sessions.cell(id)

  override fun <R : Any> claimWork(
    id: Uuid,
    change: (work: ItemWork, canAct: Boolean) -> Pair<ItemWork, R>?,
  ): R? = sessions.cell(id).claim { session ->
    change(session.work, session.isIdle)?.let { (work, result) -> session.copy(work = work) to result }
  }

  override fun deleted(id: Uuid) = sessions.forget(id)

  fun pageClosed(id: Uuid) = sessions.whileHeld(id) { it.copy(page = PageSession()) }

  fun closed(id: Uuid) = sessions.whileHeld(id) { it.copy(work = it.work.closed()) }

  fun closedExcept(open: Set<Uuid>) = sessions.held.value.keys.filterNot { it in open }.forEach(::closed)
}
