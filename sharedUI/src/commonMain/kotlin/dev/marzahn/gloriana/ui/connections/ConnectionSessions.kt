package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.ui.lists.HoldsItemWork
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkSessions
import dev.marzahn.gloriana.ui.lists.KeyedItemWork
import dev.marzahn.gloriana.ui.lists.StoredKeys
import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.PageHold
import dev.marzahn.gloriana.ui.state.StateCell
import dev.marzahn.gloriana.ui.state.part
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

internal data class ConnectionSession(
  val page: PageSession = PageSession(),
  val work: ItemWork = ItemWork(),
  val isShown: Boolean,
) {
  val isIdle: Boolean get() = page.isIdle && work.isIdle

  val canRetryModelList: Boolean get() = page.showsFailedModelList && work.isIdle

  val locksForm: Boolean get() = page.activity == PageActivity.OpeningSaved || work.activity is ItemActivity.Deleting
}

internal class PageKey

private data class HeldConnection(
  val pages: Map<PageKey, PageHold<PageSession>> = emptyMap(),
  override val work: ItemWork = ItemWork(),
) : HoldsItemWork<HeldConnection> {
  override val canActOnStored: Boolean get() = work.isIdle && pages.values.all { it.kept?.isIdle != false }

  val holdsNothing: Boolean get() = pages.isEmpty() && work.holdsNothing

  override fun withWork(work: ItemWork) = copy(work = work)

  fun shownOn(page: PageKey): ConnectionSession {
    val hold = pages[page] ?: PageHold()
    return ConnectionSession(hold.kept ?: PageSession(), work, hold.isShown)
  }

  fun with(page: PageKey, shown: ConnectionSession) = holding(page) { it.with(shown.page) }.copy(work = shown.work)

  fun opened(takesOver: (PageSession) -> Boolean): Pair<HeldConnection, PageKey> {
    val page = pages.entries.firstOrNull { (_, hold) -> !hold.isShown && hold.kept?.let(takesOver) == true }?.key
      ?: PageKey()
    return holding(page) { it.opened() } to page
  }

  fun closed(page: PageKey) = holding(page) { it.closed() }

  private fun holding(page: PageKey, change: (PageHold<PageSession>) -> PageHold<PageSession>): HeldConnection {
    val hold = change(pages[page] ?: PageHold())
    return copy(pages = if (hold.holdsNothing) pages - page else pages + (page to hold))
  }
}

private fun <K> KeyedSessions<K, HeldConnection>.page(key: K, page: PageKey): StateCell<ConnectionSession> =
  cell(key).part(of = { it.shownOn(page) }, with = { held, shown -> held.with(page, shown) })

private fun <K> heldConnections() = KeyedSessions<K, HeldConnection>({ HeldConnection() }) { _, held ->
  held.holdsNothing
}

private data class NewPagesFor(val start: NewConnectionStart, val afterSave: AfterSave)

private val ConnectionRoute.New.pages: NewPagesFor get() = NewPagesFor(start, afterSave)

class ConnectionSessions {
  private val saved = heldConnections<Uuid>()
  private val new = heldConnections<NewPagesFor>()

  val storedWork: ItemWorkSessions = KeyedItemWork(saved, StoredKeys.ById)

  internal fun work(id: Uuid): Flow<ItemWork> = saved.session(id).map { it.work }

  internal fun canActOnStored(id: Uuid): Flow<Boolean> = saved.session(id).map { it.canActOnStored }

  internal val isSavingANewConnection: Flow<Boolean> = new.held.map { all ->
    all.values.any { held -> held.pages.values.any { it.kept?.isSaving == true } }
  }

  internal fun pageOpened(route: ConnectionRoute): PageKey = when (route) {
    is ConnectionRoute.Saved -> saved.updateReturning(route.id) { it.opened(takesOver = { true }) }
    is ConnectionRoute.New -> new.updateReturning(route.pages) { it.opened(takesOver = { left -> !left.isSaving }) }
  }

  internal fun page(route: ConnectionRoute, page: PageKey): StateCell<ConnectionSession> = when (route) {
    is ConnectionRoute.Saved -> saved.page(route.id, page)
    is ConnectionRoute.New -> new.page(route.pages, page)
  }

  internal fun pageClosed(route: ConnectionRoute, page: PageKey) = when (route) {
    is ConnectionRoute.Saved -> saved.whileHeld(route.id) { it.closed(page) }
    is ConnectionRoute.New -> new.whileHeld(route.pages) { it.closed(page) }
  }
}
