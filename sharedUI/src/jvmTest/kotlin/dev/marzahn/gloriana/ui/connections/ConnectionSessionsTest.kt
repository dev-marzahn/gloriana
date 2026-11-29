package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.update
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.uuid.Uuid

class ConnectionSessionsTest {
  private val sessions = ConnectionSessions()
  private val id = Uuid.random()
  private val page = PageKey()

  @Test
  fun aFinishedDeleteForgetsTheWorkAndKeepsThePageItsShownOn() {
    sessions.page(id, page).update {
      it.copy(page = PageSession(stored = StoredRow.Gone), work = ItemWork(ItemActivity.Deleting(DeleteImpact.NoChats)))
    }

    sessions.storedWork.deleted(id)

    assertEquals(ConnectionSession(PageSession(stored = StoredRow.Gone), ItemWork()), sessions.page(id, page).value)
  }

  @Test
  fun aPageClosingLeavesAnotherPageOnTheSameConnectionAlone() {
    val other = PageKey()
    sessions.page(id, page).update { it.copy(page = PageSession(stored = StoredRow.Gone)) }
    sessions.page(id, other).update { it.copy(page = PageSession(activity = PageActivity.OpeningSaved)) }

    sessions.pageClosed(id, other)

    assertEquals(PageSession(stored = StoredRow.Gone), sessions.page(id, page).value.page)
    assertEquals(PageSession(), sessions.page(id, other).value.page)
  }

  @Test
  fun aBusyPageOnTheConnectionHoldsBackRowActions() {
    sessions.page(id, page).update { it.copy(page = PageSession(activity = PageActivity.OpeningSaved)) }

    val acted = sessions.storedWork.claimWork(id) { work, canAct -> if (canAct) work to Unit else null }

    assertEquals(null, acted)
    assertFalse(sessions.page(id, PageKey()).value.locksForm)
  }
}
