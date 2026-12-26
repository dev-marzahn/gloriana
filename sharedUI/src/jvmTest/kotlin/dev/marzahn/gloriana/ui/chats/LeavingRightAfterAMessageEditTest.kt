package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.asksToLeaveRightAfter
import dev.marzahn.gloriana.ui.testing.beforeTheNextState
import dev.marzahn.gloriana.ui.testing.inLibraryWithMainOnItsOwnThread
import dev.marzahn.gloriana.ui.testing.keepShowing
import dev.marzahn.gloriana.ui.testing.whenIt
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.koin.core.parameter.parametersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

private const val WAIT_MILLIS = 10_000L

class LeavingRightAfterAMessageEditTest {
  private fun LiveLibrary.chatViewModel() = viewModel<ChatViewModel> { parametersOf(SavedStateHandle()) }

  private fun ChatViewModel.editTheGreeting() =
    on(MessageIntent.StartEdit(checkNotNull(ui.value.state.page).messages.first().id))

  @Test
  fun theFirstKeystrokeMakesLeavingAsk() = inLibraryWithMainOnItsOwnThread { library ->
    val id = library.startedChat()
    val chat = library.chatViewModel()
    keepShowing(chat.ui)
    beforeTheNextState { chat.show(id) }
    chat.ui.whenIt<ChatUi> { it.state.page != null }
    beforeTheNextState { chat.editTheGreeting() }
    chat.ui.whenIt<ChatUi> { it.work.editing != null }

    asksToLeaveRightAfter(chat::losesEditsOnLeave) { chat.on(MessageIntent.Typed("G")) }
  }

  @Test
  @HeavyUi
  @OptIn(ExperimentalTestApi::class)
  fun backInTheSameFrameAsTheFirstKeystrokeAsksAndStaysInTheChat() = runComposeUiTest {
    LiveLibrary.use { library ->
      val route = ChatRoute(runBlocking { library.startedChat() })
      val chat = library.chatViewModel()
      val navigator = ShellNavigator(
        Destination.entries.associateWith { mutableListOf(it.root) },
        mutableStateOf(Destination.Chats),
        mutableStateOf(LibraryKind.Characters),
      ).apply { push(route) }
      setContent {
        library.Show {
          CompositionLocalProvider(LocalShellNavigator provides navigator) {
            Box(Modifier.size(400.dp, 800.dp)) {
              GlorianaTheme(WidthClass.Compact) { ChatScreen(route, viewModel = chat) }
            }
          }
        }
      }
      waitUntil(timeoutMillis = WAIT_MILLIS) { chat.ui.value.state.page != null }
      runOnIdle { chat.editTheGreeting() }
      waitUntil(timeoutMillis = WAIT_MILLIS) { chat.ui.value.work.editing != null }

      runOnIdle {
        chat.on(MessageIntent.Typed("G"))
        navigator.pop(Destination.Chats)
      }

      assertNotNull(navigator.pendingLeave)
      assertEquals(route, navigator.stack(Destination.Chats).last())
    }
  }
}
