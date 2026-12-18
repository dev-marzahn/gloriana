package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.tasks.NoticeTap
import dev.marzahn.gloriana.ui.tasks.NoticeTaps
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.runBlocking
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class ChatGoneTapTest {
  private fun ComposeUiTest.showApp(library: LiveLibrary, width: Dp): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        val taps: NoticeTaps = koinInject()
        Box(Modifier.size(width, 800.dp)) {
          GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator, messages = koinInject())
        }
        LaunchedEffect(taps, navigator) { taps.openWhileShown(navigator) }
      }
    }
    waitForIdle()
    return navigator
  }

  private fun ComposeUiTest.tapOnTheNoticeOfADeletedChatCloses(width: Dp) = LiveLibrary.use { library ->
    val id = runBlocking {
      library.startedChat().also {
        assertEquals(ChatDeleteResult.Deleted, library.koin.get<ChatRepository>().delete(it))
      }
    }
    val navigator = showApp(library, width)

    library.koin.get<NoticeTaps>().tapped(NoticeTap.Chat(id))
    waitUntil(timeoutMillis = WAIT_MILLIS) { navigator.current == Destination.Chats }
    waitUntil(timeoutMillis = WAIT_MILLIS) { ChatRoute(id) !in navigator.stack(Destination.Chats) }

    assertEquals(listOf(Destination.Chats.root), navigator.stack(Destination.Chats))
  }

  @Test
  fun aNoticeTapForADeletedChatClosesItsPageOnAPhone() = runComposeUiTest {
    tapOnTheNoticeOfADeletedChatCloses(400.dp)
  }

  @Test
  fun aNoticeTapForADeletedChatClosesItsWorkbenchPane() = runComposeUiTest {
    tapOnTheNoticeOfADeletedChatCloses(1400.dp)
  }
}
