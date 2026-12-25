package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.keys.SealedSecret
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.open_connection
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.see_the_log
import dev.marzahn.gloriana.ui.testing.hostSaying
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ImproveWritingFailedNoteTest {
  @Test
  fun showsRetryOpenConnectionAndSeeTheLogAndFiresEachAction() = runComposeUiTest {
    val connection = testConnection(name = "Work", key = SealedSecret(byteArrayOf(1)))
    val logId = Uuid.random()
    val page = testChatPage(
      chat = testChat(connectionId = connection.id),
      logs = KeptLogs.Known(setOf(logId)),
    ).copy(connection = connection)
    val said = hostSaying("Invalid key")
    val note = ChatNote.ImproveWritingFailed(
      failure = ReplyFailure.Host(ModelApiError.KeyRejected(401, said)),
      connection = connection,
      logId = logId,
    )
    var retried = 0
    var openedConnection: Uuid? = null
    var openedLog: Uuid? = null

    setContent {
      GlorianaTheme(WidthClass.Compact) {
        ImproveWritingFailedNote(
          note = note,
          page = page,
          onDismiss = {},
          onRetry = { retried++ },
          onOpenConnection = { openedConnection = it },
          onOpenLog = { openedLog = it },
        )
      }
    }

    val retryLabel = runBlocking { getString(Res.string.retry) }
    val openConnectionLabel = runBlocking { getString(Res.string.open_connection, "Work") }
    val seeLogLabel = runBlocking { getString(Res.string.see_the_log) }

    onNodeWithText(retryLabel).assertIsEnabled().performClick()
    onNodeWithText(openConnectionLabel).assertIsEnabled().performClick()
    onNodeWithText(seeLogLabel).assertIsEnabled().performClick()

    assertEquals(1, retried)
    assertEquals(connection.id, openedConnection)
    assertEquals(logId, openedLog)
  }

  @Test
  fun disablesRetryWhileGeneratingAndOmitsMissingLogOrUnrelatedConnection() = runComposeUiTest {
    val connection = testConnection(name = "Work", key = SealedSecret(byteArrayOf(1)))
    val page = testChatPage(
      chat = testChat(connectionId = connection.id),
      writing = true,
      logs = KeptLogs.Known(emptySet()),
    ).copy(connection = connection)
    val said = hostSaying("Host overloaded")
    val note = ChatNote.ImproveWritingFailed(
      failure = ReplyFailure.Host(ModelApiError.HostError(500, said)),
      connection = connection,
      logId = Uuid.random(),
    )

    setContent {
      GlorianaTheme(WidthClass.Compact) {
        ImproveWritingFailedNote(
          note = note,
          page = page,
          onDismiss = {},
          onRetry = {},
          onOpenConnection = {},
          onOpenLog = {},
        )
      }
    }

    val retryLabel = runBlocking { getString(Res.string.retry) }
    val openConnectionLabel = runBlocking { getString(Res.string.open_connection, "Work") }
    val seeLogLabel = runBlocking { getString(Res.string.see_the_log) }

    onNodeWithText(retryLabel).assertIsNotEnabled()
    onNodeWithText(openConnectionLabel).assertDoesNotExist()
    onNodeWithText(seeLogLabel).assertDoesNotExist()
  }
}
