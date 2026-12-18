package dev.marzahn.gloriana.ui.settings.summary

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.summary.SummaryConnection
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.picker_all_connections
import dev.marzahn.gloriana.ui.resources.picker_clear_search
import dev.marzahn.gloriana.ui.resources.picker_count
import dev.marzahn.gloriana.ui.resources.picker_no_connections_match
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.snack_summary_settings_saved
import dev.marzahn.gloriana.ui.resources.summary_connection_current_chat
import dev.marzahn.gloriana.ui.resources.summary_connection_picker_title
import dev.marzahn.gloriana.ui.resources.summary_settings
import dev.marzahn.gloriana.ui.resources.summary_use_defaults
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.text.grouped
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L
private val EXPANDED_WIDTH = 1200.dp
private val WINDOW_HEIGHT = 900.dp

private const val PROMPT_FIELD = 0
private const val MESSAGES_FIELD = 1
private const val TOKENS_FIELD = 2
private const val LAYERS_FIELD = 6

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SummarySettingsScreenTest {
  private suspend fun ComposeUiTest.openSummarySettings(library: LiveLibrary, width: Dp = EXPANDED_WIDTH) {
    setContent { library.Show { Box(Modifier.size(width, WINDOW_HEIGHT)) { App() } } }
    val destination = getString(Res.string.destination_settings)
    tap((hasText(destination) or hasContentDescription(destination)) and hasClickAction())
    val row = hasText(getString(Res.string.summary_settings)) and hasClickAction()
    waitFor(hasScrollToNodeAction())
    onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(row)
    tap(row)
    waitFor(hasText(getString(Res.string.summary_use_defaults)))
  }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  @Test
  fun opensFromSettingsShowsDefaultsAndSavesChosenConnectionAndNumbers() = LiveLibrary.use { library ->
    val connection = library.created("Summariser")
    runComposeUiTest {
      openSummarySettings(library)

      onNode(hasText(getString(Res.string.save)) and hasClickAction()).assertIsNotEnabled()
      onNode(hasText(getString(Res.string.summary_use_defaults)) and hasClickAction()).assertIsNotEnabled()
      waitFor(hasText(getString(Res.string.summary_connection_current_chat)))
      waitFor(
        hasText(
          "A chat sends its latest 30 to 33 messages as written. " +
            "A Layer 0 Snippet covers 3 messages, a Layer 1 Snippet 9, a Layer 2 Snippet 27.",
        ),
      )

      tap(hasText(getString(Res.string.summary_connection_current_chat)) and hasClickAction())
      waitFor(hasText(getString(Res.string.summary_connection_picker_title)))
      tap(hasText("Summariser") and hasClickAction() and hasAnyAncestor(isDialog()))
      waitForIdle()

      onAllNodes(hasSetTextAction())[PROMPT_FIELD].performTextReplacement("Short summary prompt.")
      val numberFieldWidths = (MESSAGES_FIELD..LAYERS_FIELD).map { index ->
        onAllNodes(hasSetTextAction())[index].performScrollTo().getBoundsInRoot().width
      }
      assertEquals(1, numberFieldWidths.toSet().size, "Expected equal number field widths, got $numberFieldWidths")
      onAllNodes(hasSetTextAction())[MESSAGES_FIELD].performScrollTo().performTextReplacement("24")
      onAllNodes(hasSetTextAction())[TOKENS_FIELD].performScrollTo().performTextReplacement("3000")

      onNode(hasText(getString(Res.string.save)) and hasClickAction())
        .performScrollTo()
        .assertIsEnabled()
        .performClick()
      waitFor(hasText(getString(Res.string.snack_summary_settings_saved)))

      val stored = runBlocking { library.koin.get<SummarySettingsStore>().current() }
      assertEquals(
        SummarySettings(
          verbatimMessages = 24,
          verbatimTokens = 3_000,
          summaryPrompt = "Short summary prompt.",
          summaryConnection = SummaryConnection.Chosen(connection.id),
        ),
        stored,
      )
    }
  }

  @Test
  fun outOfRangeValueRefusesSaveAndShowsFieldError() = LiveLibrary.use { library ->
    runComposeUiTest {
      openSummarySettings(library)

      onAllNodes(hasSetTextAction())[MESSAGES_FIELD].performTextReplacement("1")
      onNode(hasText(getString(Res.string.save)) and hasClickAction()).assertIsEnabled().performClick()

      waitFor(hasText("Use a whole number from 2 to ${grouped(1_000)}."))
      val stored = runBlocking { library.koin.get<SummarySettingsStore>().current() }
      assertEquals(SummarySettings(), stored)
    }
  }

  @Test
  fun connectionPickerSearchesCurrentChatAndConnectionsAndShowsNoMatch() = LiveLibrary.use { library ->
    library.created("Summariser")
    runComposeUiTest {
      openSummarySettings(library)

      tap(hasText(getString(Res.string.summary_connection_current_chat)) and hasClickAction())
      waitFor(hasText(getString(Res.string.summary_connection_picker_title)))
      waitFor(hasText(getString(Res.string.picker_all_connections, 1)) and hasAnyAncestor(isDialog()))

      val searchField = hasSetTextAction() and hasAnyAncestor(isDialog())
      onNode(searchField).performTextReplacement("Current")
      waitFor(hasText(getString(Res.string.picker_count, 1, 2)) and hasAnyAncestor(isDialog()))
      waitFor(hasText(getString(Res.string.summary_connection_current_chat)) and hasAnyAncestor(isDialog()))

      onNode(searchField).performTextReplacement("zzz")
      waitFor(hasText(getString(Res.string.picker_no_connections_match, "zzz")) and hasAnyAncestor(isDialog()))
      tap(hasText(getString(Res.string.picker_clear_search)) and hasClickAction() and hasAnyAncestor(isDialog()))
      waitFor(hasText(getString(Res.string.picker_all_connections, 1)) and hasAnyAncestor(isDialog()))
    }
  }

  @Test
  fun previewUpdatesAsFieldsChangeAndHidesOnInvalidInput() = LiveLibrary.use { library ->
    runComposeUiTest {
      openSummarySettings(library)

      onAllNodes(hasSetTextAction())[MESSAGES_FIELD].performTextReplacement("10")
      waitFor(
        hasText(
          "A chat sends its latest 10 to 13 messages as written. " +
            "A Layer 0 Snippet covers 3 messages, a Layer 1 Snippet 9, a Layer 2 Snippet 27.",
        ),
      )

      onAllNodes(hasSetTextAction())[MESSAGES_FIELD].performTextReplacement("1")
      waitUntil(timeoutMillis = WAIT_MILLIS) {
        onAllNodes(hasText("A chat sends its latest", substring = true)).fetchSemanticsNodes().isEmpty()
      }
    }
  }
}
