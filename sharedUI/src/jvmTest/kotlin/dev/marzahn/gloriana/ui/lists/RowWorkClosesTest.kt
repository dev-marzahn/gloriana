package dev.marzahn.gloriana.ui.lists

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.connections.ConnectionSessions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class RowWorkClosesTest {
  private val sessions = ConnectionSessions().storedWork
  private val open = Uuid.random()
  private val elsewhere = Uuid.random()

  private fun ItemWorkSessions.askedToDelete(id: Uuid) =
    claimWork(id) { work, _ -> work.copy(activity = ItemActivity.ConfirmingDelete(DeleteImpact.NoChats)) to Unit }

  private fun asking(): Set<Uuid> = runBlocking { sessions.rowWork.first().keys }

  @Test
  fun hidingTheListClosesRowWorkExceptOnOpenPages() = runComposeUiTest {
    sessions.askedToDelete(open)
    sessions.askedToDelete(elsewhere)
    var shown by mutableStateOf(true)
    setContent { RowWorkClosesWhenHidden(sessions, { shown }, { setOf(open) }) }
    waitForIdle()
    assertEquals(setOf(open, elsewhere), asking())

    shown = false
    waitForIdle()

    assertEquals(setOf(open), asking())
  }
}
