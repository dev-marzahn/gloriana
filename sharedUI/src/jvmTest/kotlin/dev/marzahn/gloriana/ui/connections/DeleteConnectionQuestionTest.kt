package dev.marzahn.gloriana.ui.connections

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.connection_delete_summary_paused
import dev.marzahn.gloriana.ui.resources.connection_delete_summary_to_current_chat
import dev.marzahn.gloriana.ui.resources.connection_delete_summary_to_default
import dev.marzahn.gloriana.ui.resources.delete_connection_chats
import dev.marzahn.gloriana.ui.resources.delete_connection_chats_cleared
import dev.marzahn.gloriana.ui.resources.delete_title
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L
private const val CHATS = 3

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class DeleteConnectionQuestionTest {
  private fun ComposeUiTest.shows(text: String): Boolean = onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

  @Test
  fun theQuestionSaysWhereTheChatsGoAndSaysNothingWhenItCannotTell() = LiveLibrary.use { library ->
    val work = library.created("Work")
    runComposeUiTest {
      var impact by mutableStateOf<DeleteImpact>(DeleteImpact.MovesChats(CHATS, to = "Home"))
      setContent {
        GlorianaTheme(WidthClass.of(412.dp)) {
          DeleteConnectionQuestion(
            work,
            false,
            SummariesOnDelete.Unaffected,
            ItemWork(ItemActivity.ConfirmingDelete(impact)),
            {},
            {},
          )
        }
      }
      val moved = getPluralString(Res.plurals.delete_connection_chats, CHATS, CHATS, "Home")
      val cleared = getPluralString(Res.plurals.delete_connection_chats_cleared, CHATS, CHATS)
      val title = getString(Res.string.delete_title, "Work")
      waitUntil(timeoutMillis = WAIT_MILLIS) { shows(title) }
      val linesFor = { shown: DeleteImpact ->
        impact = shown
        waitForIdle()
        listOf(shows(moved), shows(cleared))
      }

      assertEquals(listOf(true, false), linesFor(DeleteImpact.MovesChats(CHATS, to = "Home")))
      assertEquals(listOf(false, true), linesFor(DeleteImpact.LeavesChats(CHATS)))
      assertEquals(listOf(false, false), linesFor(DeleteImpact.NoChats))
      assertEquals(listOf(false, false), linesFor(DeleteImpact.Unknown))
    }
  }

  @Test
  fun theQuestionSaysWhereSummariesGoAndWhenTheyPause() = LiveLibrary.use { library ->
    val work = library.created("Work")
    runComposeUiTest {
      var summaries by mutableStateOf<SummariesOnDelete>(SummariesOnDelete.Unaffected)
      var impact by mutableStateOf<DeleteImpact>(DeleteImpact.NoChats)
      setContent {
        GlorianaTheme(WidthClass.of(412.dp)) {
          DeleteConnectionQuestion(work, false, summaries, ItemWork(ItemActivity.ConfirmingDelete(impact)), {}, {})
        }
      }
      val toDefault = getString(Res.string.connection_delete_summary_to_default, "Home")
      val toCurrentChat = getString(Res.string.connection_delete_summary_to_current_chat)
      val pausedInThem = getPluralString(Res.plurals.connection_delete_summary_paused, CHATS)
      val pausedInIt = getPluralString(Res.plurals.connection_delete_summary_paused, 1)
      val title = getString(Res.string.delete_title, "Work")
      waitUntil(timeoutMillis = WAIT_MILLIS) { shows(title) }
      val linesFor = { shownSummaries: SummariesOnDelete, shownImpact: DeleteImpact ->
        summaries = shownSummaries
        impact = shownImpact
        waitForIdle()
        listOf(shows(toDefault), shows(toCurrentChat), shows(pausedInThem), shows(pausedInIt))
      }
      val moving = DeleteImpact.MovesChats(CHATS, to = "Home")
      val leaving = DeleteImpact.LeavesChats(CHATS)

      assertEquals(
        listOf(true, false, false, false),
        linesFor(SummariesOnDelete.MoveToDefault("Home"), moving),
      )
      assertEquals(listOf(false, true, true, false), linesFor(SummariesOnDelete.MoveToCurrentChat, leaving))
      assertEquals(
        listOf(false, true, false, true),
        linesFor(SummariesOnDelete.MoveToCurrentChat, DeleteImpact.LeavesChats(1)),
      )
      assertEquals(
        listOf(false, true, false, false),
        linesFor(SummariesOnDelete.MoveToCurrentChat, DeleteImpact.NoChats),
      )
      assertEquals(listOf(false, false, true, false), linesFor(SummariesOnDelete.StayOnCurrentChat, leaving))
      assertEquals(listOf(false, false, false, false), linesFor(SummariesOnDelete.StayOnCurrentChat, moving))
      assertEquals(listOf(false, false, false, false), linesFor(SummariesOnDelete.Unaffected, leaving))
      assertEquals(listOf(false, false, false, false), linesFor(SummariesOnDelete.Unaffected, DeleteImpact.Unknown))
    }
  }
}
