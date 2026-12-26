package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.chats.ChatsRoute
import dev.marzahn.gloriana.ui.library.LibraryRoute
import dev.marzahn.gloriana.ui.settings.SettingsRoute
import kotlin.test.Test
import kotlin.test.assertEquals

private const val CHATS = "Chats"
private const val CHARACTERS = "Characters"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class OnReselectTest {
  private data object Page : NavKey

  private val resets = mutableListOf<String>()
  private lateinit var navigator: ShellNavigator

  private fun ComposeUiTest.showTabs() = setContent {
    navigator = rememberShellNavigator(Destination.Library)
    Box(Modifier.size(700.dp, 700.dp)) {
      GlorianaApp(
        entryProvider<NavKey> {
          entry<ChatsRoute> { OnReselect(Destination.Chats) { resets += CHATS } }
          entry<LibraryRoute> {
            if (navigator.libraryKind == LibraryKind.Characters) {
              OnReselect(Destination.Library) { resets += CHARACTERS }
            }
          }
          entry<SettingsRoute> { }
          entry<Page> { Text("Page") }
        },
        navigator = navigator,
        escapeKey = EscapeKey(),
      )
    }
  }

  private fun ComposeUiTest.then(move: ShellNavigator.() -> Unit) {
    runOnIdle { navigator.move() }
    waitForIdle()
  }

  @Test
  fun eachTapOnTheShownTabResetsOnlyItsOwnListAndOnlyOnce() = runComposeUiTest {
    showTabs()
    then { select(Destination.Library) }
    then { select(Destination.Chats) }
    then { select(Destination.Library) }
    assertEquals(listOf(CHARACTERS), resets)

    then { select(Destination.Library) }
    assertEquals(listOf(CHARACTERS, CHARACTERS), resets)
  }

  @Test
  fun aTapWhilePagesCoverTheListResetsItOnceWhenItShowsAgain() = runComposeUiTest {
    showTabs()
    then { push(Page) }
    then { select(Destination.Library) }
    assertEquals(listOf(CHARACTERS), resets)

    then { push(Page) }
    then { pop(Destination.Library) }
    assertEquals(listOf(CHARACTERS), resets)
  }

  @Test
  fun aTapOnALibraryKindWithNothingToResetLeavesTheNextKindAlone() = runComposeUiTest {
    showTabs()
    then { showLibraryKind(LibraryKind.RegexSets) }
    then { select(Destination.Library) }
    then { showLibraryKind(LibraryKind.Characters) }

    assertEquals(emptyList(), resets)
  }
}
