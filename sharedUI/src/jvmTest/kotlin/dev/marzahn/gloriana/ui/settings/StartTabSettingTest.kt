package dev.marzahn.gloriana.ui.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.settings.StartTab
import dev.marzahn.gloriana.logic.settings.StartTabs
import dev.marzahn.gloriana.logic.settings.Tab
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.start_tab_not_changed
import dev.marzahn.gloriana.ui.resources.start_tab_row_description
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.testing.text
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class StartTabSettingTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitGone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  private fun row(choice: StartTab) =
    hasContentDescription(text(Res.string.start_tab_row_description, text(choice.label)))

  private fun option(choice: StartTab) =
    hasText(text(choice.label)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

  private fun ComposeUiTest.openStartTabChoice(library: LiveLibrary, current: StartTab) {
    setContent { library.Show { App() } }
    tapDestination(Res.string.destination_settings)
    waitFor(hasScrollToNodeAction())
    onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(row(current))
    tap(row(current))
    waitFor(option(current) and isSelected())
  }

  private fun LiveLibrary.storedChoice() = runBlocking { koin.get<StartTabs>().choice.first() }

  @Test
  fun pickingAChoiceSavesItSaysSoAndTheRowShowsIt() = LiveLibrary.use { library ->
    runComposeUiTest {
      openStartTabChoice(library, StartTab.LastTabUsed)

      tap(option(StartTab.Fixed(Tab.Library)))

      waitFor(hasText(text(StartTab.Fixed(Tab.Library).savedMessage)))
      waitGone(option(StartTab.Fixed(Tab.Library)))
      waitFor(row(StartTab.Fixed(Tab.Library)))
    }
    assertEquals(StartTab.Fixed(Tab.Library), library.storedChoice())
  }

  @Test
  fun pickingTheCurrentChoiceClosesWithoutASnackbar() = LiveLibrary.use { library ->
    runComposeUiTest {
      openStartTabChoice(library, StartTab.LastTabUsed)

      tap(option(StartTab.LastTabUsed))

      waitGone(option(StartTab.LastTabUsed))
      assertEquals(0, onAllNodes(hasText(text(StartTab.LastTabUsed.savedMessage))).fetchSemanticsNodes().size)
    }
  }

  @Test
  fun aChoiceThatCantBeSavedKeepsTheSheetOpenAndSaysSo() = LiveLibrary.use { library ->
    library.refuseChangesTo("library_settings")
    runComposeUiTest {
      openStartTabChoice(library, StartTab.LastTabUsed)

      tap(option(StartTab.Fixed(Tab.Chats)))

      waitFor(hasText(text(Res.string.start_tab_not_changed), substring = true))
      waitFor(option(StartTab.LastTabUsed) and isSelected())
      assertEquals(0, onAllNodes(hasText(text(StartTab.Fixed(Tab.Chats).savedMessage))).fetchSemanticsNodes().size)
    }
    assertEquals(StartTab.LastTabUsed, library.storedChoice())
  }
}
