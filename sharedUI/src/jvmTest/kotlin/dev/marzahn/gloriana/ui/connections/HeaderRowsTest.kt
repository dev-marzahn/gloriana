package dev.marzahn.gloriana.ui.connections

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.connection.HeaderDraft
import dev.marzahn.gloriana.logic.connection.HeaderValueInput
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.NoKeychain
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class HeaderRowsTest {
  private suspend fun ComposeUiTest.openConnection(library: LiveLibrary, headers: List<HeaderDraft> = emptyList()) {
    library.created("Work", KeyInput.Entered("sk-made-up"), headers)
    setContent { library.Show { App() } }
    navigate(hasContentDescription(getString(Res.string.destination_settings)) and hasClickAction())
    navigate(hasText("Work") and hasClickAction() and !hasSetTextAction())
  }

  private fun ComposeUiTest.navigate(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) =
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performScrollTo().performClick()
  }

  @Test
  fun aSavedHeaderIsReplacedAndKeptAgain() = LiveLibrary.use { library ->
    runComposeUiTest {
      openConnection(library, listOf(HeaderDraft("X-Team", HeaderValueInput.Entered("team-1"))))
      waitFor(hasContentDescription("Remove X-Team"))

      tap(hasContentDescription("Replace value"))
      waitFor(hasSetTextAction() and hasText("Its value"))

      tap(hasContentDescription("Keep the saved value"))
      waitFor(hasContentDescription("Replace value"))
    }
  }

  @Test
  fun headerBlocksKeepAGapBetweenThem() = LiveLibrary.use { library ->
    runComposeUiTest {
      openConnection(
        library,
        listOf(
          HeaderDraft("X-Team", HeaderValueInput.Entered("team-1")),
          HeaderDraft("X-Region", HeaderValueInput.Entered("eu")),
        ),
      )
      waitFor(hasContentDescription("Remove X-Region"))

      val blocks = onAllNodesWithTag(HEADER_BLOCK_TAG)
      val firstEnds = blocks[0].getUnclippedBoundsInRoot().bottom
      val secondStarts = blocks[1].getUnclippedBoundsInRoot().top
      assertTrue(secondStarts > firstEnds, "the first header ends at $firstEnds, the second starts at $secondStarts")
    }
  }

  @Test
  fun addingAHeaderFocusesItsName() = LiveLibrary.use { library ->
    runComposeUiTest {
      openConnection(library)

      tap(hasText("Add a header") and hasClickAction())

      waitFor(hasContentDescription("Remove header"))
      val name = hasSetTextAction() and hasText("X-Title")
      waitFor(name)
      waitUntil(timeoutMillis = WAIT_MILLIS) {
        runCatching { onNode(name).assertIsFocused() }.isSuccess
      }
    }
  }

  @Test
  fun aRenameRefusedByLockedKeysLeavesTheSavedNameInTheFocusedField() = LiveLibrary.use(NoKeychain) { library ->
    library.protectWithPassphrase("correct horse")
    val header = HeaderDraft("X-Team", HeaderValueInput.Entered("team-1"))
    val saved = library.created("Work", KeyInput.Entered("sk-made-up"), listOf(header))
    library.restart()
    library.needKeys()
    val page = library.viewModel<ConnectionViewModel>()
    val focus = FocusRequesters()
    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.Compact) {
          val state by page.state.collectAsState()
          (state as? ConnectionPageState.Shown)?.let { HeaderRows(it, FormEditing(it, focus, page::on)) }
        }
      }
      page.show(ConnectionRoute.Saved(saved.id))
      val savedName = hasSetTextAction() and hasText("X-Team")
      waitFor(savedName)

      onNode(savedName).performTextInput("s")
      waitUntil(timeoutMillis = WAIT_MILLIS) { page.shownActivity() is PageActivity.Unlocking }
      page.on(PageIntent.Passphrase(PassphraseIntent.Cancel))
      waitUntil(timeoutMillis = WAIT_MILLIS) { page.shownActivity() == PageActivity.Idle }

      waitFor(savedName)
      onNode(savedName).assertIsFocused()
    }
  }

  private fun ConnectionViewModel.shownActivity() = (state.value as? ConnectionPageState.Shown)?.activity
}
