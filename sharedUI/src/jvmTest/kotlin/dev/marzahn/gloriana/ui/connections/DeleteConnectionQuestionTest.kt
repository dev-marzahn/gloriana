package dev.marzahn.gloriana.ui.connections

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.resources.Res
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
class DeleteConnectionQuestionTest {
  private fun ComposeUiTest.shows(text: String): Boolean = onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

  @Test
  fun theQuestionSaysWhereTheChatsGoAndSaysNothingWhenItCannotTell() = LiveLibrary.use { library ->
    val work = library.created("Work")
    runComposeUiTest {
      var impact by mutableStateOf<DeleteImpact>(DeleteImpact.MovesChats(CHATS, movingTo = "Home"))
      setContent {
        GlorianaTheme(WidthClass.of(412.dp)) {
          DeleteConnectionQuestion(work, false, ItemWork(ItemActivity.ConfirmingDelete(impact)), {}, {})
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

      assertEquals(listOf(true, false), linesFor(DeleteImpact.MovesChats(CHATS, movingTo = "Home")))
      assertEquals(listOf(false, true), linesFor(DeleteImpact.MovesChats(CHATS, movingTo = null)))
      assertEquals(listOf(false, false), linesFor(DeleteImpact.NoChats))
      assertEquals(listOf(false, false), linesFor(DeleteImpact.Unknown))
    }
  }
}
