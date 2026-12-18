package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.connections.ConnectionPageFrom
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.openConnection
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.composer_placeholder
import dev.marzahn.gloriana.ui.resources.composer_send
import dev.marzahn.gloriana.ui.resources.make_default
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.not_made_default
import dev.marzahn.gloriana.ui.resources.open_connection
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.inDetailHeader
import dev.marzahn.gloriana.ui.testing.tap
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class OpenConnectionFromChatTest {
  private fun LiveLibrary.chatOn(connectionId: Uuid): Uuid = runBlocking {
    val chats = koin.get<ChatRepository>()
    val defaults = chats.newChatDefaults()
    val chat = NewChat(
      importedCharacter("Ada"),
      checkNotNull(defaults.personaId),
      checkNotNull(defaults.presetId),
      connectionId,
    )
    assertIs<StartChatResult.Started>(chats.start(chat)).chatId
  }

  private fun ComposeUiTest.showChat(library: LiveLibrary, id: Uuid): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(400.dp, 800.dp)) {
          GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator, messages = koinInject())
        }
      }
    }
    runOnIdle {
      navigator.select(Destination.Chats)
      navigator.push(ChatRoute(id), Destination.Chats)
    }
    return navigator
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) =
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

  private fun ComposeUiTest.openFromTheKeysMissingNote(connectionName: String) {
    val composer = hasSetTextAction() and hasText(runBlocking { getString(Res.string.composer_placeholder) })
    waitFor(composer)
    onNode(composer).performTextInput("Hello")
    onNode(hasContentDescription(runBlocking { getString(Res.string.composer_send) }) and hasClickAction())
      .performClick()
    val open = hasText(runBlocking { getString(Res.string.open_connection, connectionName) }) and hasClickAction()
    waitFor(open)
    onNode(open).performClick()
  }

  private fun LiveLibrary.connectionWithItsKeyLost(name: String): Uuid {
    val connection = created(name, KeyInput.Entered("sk-made-up"))
    loseTheDeviceKeysetFile()
    restart()
    return connection.id
  }

  @Test
  fun theChatsOpenConnectionGoesBackToTheChatAndLeavesSettingsAsItWas() = runComposeUiTest {
    LiveLibrary.use { library ->
      val connectionId = library.connectionWithItsKeyLost("Home box")
      val id = library.chatOn(connectionId)
      val navigator = showChat(library, id)

      openFromTheKeysMissingNote("Home box")

      waitFor(hasSetTextAction() and hasText("Home box"))
      assertEquals(Destination.Chats, navigator.current)
      assertEquals(
        ConnectionRoute.Saved(connectionId, ConnectionPageFrom.Chat),
        navigator.stack(Destination.Chats).last(),
      )
      assertEquals(listOf(Destination.Settings.root), navigator.stack(Destination.Settings))

      onNode(hasContentDescription(runBlocking { getString(Res.string.back_to_chat) }) and hasClickAction())
        .performClick()

      waitForIdle()
      assertEquals(Destination.Chats, navigator.current)
      assertEquals(ChatRoute(id), navigator.stack(Destination.Chats).last())
      assertEquals(listOf(Destination.Settings.root), navigator.stack(Destination.Settings))
    }
  }

  @Test
  fun goingBackToTheChatKeepsTheNoteOfTheSameConnectionOpenOnSettings() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.created("Work")
      val connectionId = library.connectionWithItsKeyLost("Home box")
      val id = library.chatOn(connectionId)
      val navigator = showChat(library, id)
      runOnIdle { navigator.openConnection(ConnectionRoute.Saved(connectionId)) }
      library.refuseChangesTo("library_settings")
      tap(hasContentDescription(runBlocking { getString(Res.string.more_for, "Home box") }).inDetailHeader())
      tap(hasText(runBlocking { getString(Res.string.make_default) }) and hasClickAction())
      val notMadeDefault = hasText(runBlocking { getString(Res.string.not_made_default, "Home box") }, substring = true)
      waitFor(notMadeDefault)
      runOnIdle { navigator.select(Destination.Chats) }
      openFromTheKeysMissingNote("Home box")
      waitFor(hasSetTextAction() and hasText("Home box"))

      tap(hasContentDescription(runBlocking { getString(Res.string.back_to_chat) }) and hasClickAction())

      waitForIdle()
      assertEquals(ChatRoute(id), navigator.stack(Destination.Chats).last())
      runOnIdle { navigator.select(Destination.Settings) }
      waitForIdle()
      assertEquals(ConnectionRoute.Saved(connectionId), navigator.stack(Destination.Settings).last())
      onNode(notMadeDefault).assertExists()
    }
  }
}
