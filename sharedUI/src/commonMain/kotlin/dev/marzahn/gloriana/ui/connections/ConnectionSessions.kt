package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.ui.lists.HoldsItemWork
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkSessions
import dev.marzahn.gloriana.ui.lists.KeyedItemWork
import dev.marzahn.gloriana.ui.lists.StoredKeys
import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.StateCell
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal data class ConnectionSession(
  val page: PageSession = PageSession(),
  override val work: ItemWork = ItemWork(),
) : HoldsItemWork<ConnectionSession> {
  val isIdle: Boolean get() = page.isIdle && work.isIdle

  val canRetryModelList: Boolean get() = page.showsFailedModelList && work.isIdle

  override val canActOnStored: Boolean get() = isIdle

  val locksForm: Boolean get() = page.activity == PageActivity.OpeningSaved || work.activity is ItemActivity.Deleting

  val holdsNothing: Boolean get() = page == PageSession() && work.holdsNothing

  override fun withWork(work: ItemWork) = copy(work = work)
}

class ConnectionSessions {
  private val sessions = KeyedSessions<Uuid, ConnectionSession>({ ConnectionSession() }) { _, session ->
    session.holdsNothing
  }

  val storedWork: ItemWorkSessions = KeyedItemWork(sessions, StoredKeys.ById)

  internal fun session(id: Uuid): Flow<ConnectionSession> = sessions.session(id)

  internal fun cell(id: Uuid): StateCell<ConnectionSession> = sessions.cell(id)

  fun pageClosed(id: Uuid) = sessions.whileHeld(id) { it.copy(page = PageSession()) }
}
