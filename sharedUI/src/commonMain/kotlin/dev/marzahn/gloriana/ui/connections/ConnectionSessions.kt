package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.ui.lists.HoldsItemWork
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkSessions
import dev.marzahn.gloriana.ui.lists.KeyedItemWork
import dev.marzahn.gloriana.ui.lists.StoredKeys
import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.StateCell
import dev.marzahn.gloriana.ui.state.part
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

internal data class ConnectionSession(
  val page: PageSession = PageSession(),
  val work: ItemWork = ItemWork(),
) {
  val isIdle: Boolean get() = page.isIdle && work.isIdle

  val canRetryModelList: Boolean get() = page.showsFailedModelList && work.isIdle

  val locksForm: Boolean get() = page.activity == PageActivity.OpeningSaved || work.activity is ItemActivity.Deleting
}

internal class PageKey

private data class HeldConnection(
  val pages: Map<PageKey, PageSession> = emptyMap(),
  override val work: ItemWork = ItemWork(),
) : HoldsItemWork<HeldConnection> {
  override val canActOnStored: Boolean get() = work.isIdle && pages.values.all { it.isIdle }

  val holdsNothing: Boolean get() = pages.isEmpty() && work.holdsNothing

  override fun withWork(work: ItemWork) = copy(work = work)

  fun shownOn(page: PageKey) = ConnectionSession(pages[page] ?: PageSession(), work)

  fun with(page: PageKey, shown: ConnectionSession) = HeldConnection(
    pages = if (shown.page == PageSession()) pages - page else pages + (page to shown.page),
    work = shown.work,
  )
}

class ConnectionSessions {
  private val sessions = KeyedSessions<Uuid, HeldConnection>({ HeldConnection() }) { _, held -> held.holdsNothing }

  val storedWork: ItemWorkSessions = KeyedItemWork(sessions, StoredKeys.ById)

  internal fun work(id: Uuid): Flow<ItemWork> = sessions.session(id).map { it.work }

  internal fun page(id: Uuid, page: PageKey): StateCell<ConnectionSession> =
    sessions.cell(id).part(of = { it.shownOn(page) }, with = { held, shown -> held.with(page, shown) })

  internal fun pageClosed(id: Uuid, page: PageKey) =
    sessions.whileHeld(id) { it.copy(pages = it.pages - page) }
}
