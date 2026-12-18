package dev.marzahn.gloriana.ui.settings.writing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.logic.writing.WritingSettings
import dev.marzahn.gloriana.logic.writing.WritingSettingsStore
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_settings
import dev.marzahn.gloriana.ui.resources.connection_pick_current_chat
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.discard
import dev.marzahn.gloriana.ui.resources.discard_writing_settings
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.snack_writing_settings_saved
import dev.marzahn.gloriana.ui.resources.writing_connection_picker_title
import dev.marzahn.gloriana.ui.resources.writing_prompt_empty_error
import dev.marzahn.gloriana.ui.resources.writing_settings
import dev.marzahn.gloriana.ui.resources.writing_use_defaults
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L
private val PHONE_WIDTH = 412.dp
private val EXPANDED_WIDTH = 1200.dp
private val WINDOW_HEIGHT = 900.dp

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class WritingSettingsScreenTest {
  private suspend fun ComposeUiTest.openWritingSettings(library: LiveLibrary, width: Dp = EXPANDED_WIDTH) {
    setContent { library.Show { Box(Modifier.size(width, WINDOW_HEIGHT)) { App() } } }
    val destination = getString(Res.string.destination_settings)
    tap((hasText(destination) or hasContentDescription(destination)) and hasClickAction())
    val row = hasText(getString(Res.string.writing_settings)) and hasClickAction()
    waitFor(hasScrollToNodeAction())
    onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(row)
    tap(row)
    waitFor(hasText(getString(Res.string.writing_use_defaults)))
  }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  @Test
  fun opensFromSettingsShowsDefaultsAndSavesChosenConnectionAndPrompt() = LiveLibrary.use { library ->
    val connection = library.created("Editor")
    runComposeUiTest {
      openWritingSettings(library)

      onNode(hasText(getString(Res.string.save)) and hasClickAction()).assertIsNotEnabled()
      onNode(hasText(getString(Res.string.writing_use_defaults)) and hasClickAction()).assertIsNotEnabled()
      waitFor(hasText(getString(Res.string.connection_pick_current_chat)))

      tap(hasText(getString(Res.string.connection_pick_current_chat)) and hasClickAction())
      waitFor(hasText(getString(Res.string.writing_connection_picker_title)))
      tap(hasText("Editor") and hasClickAction() and hasAnyAncestor(isDialog()))
      waitForIdle()

      onAllNodes(hasSetTextAction())[0].performTextReplacement("Short improve prompt.")
      onNode(hasText(getString(Res.string.save)) and hasClickAction())
        .performScrollTo()
        .assertIsEnabled()
        .performClick()
      waitFor(hasText(getString(Res.string.snack_writing_settings_saved)))

      val stored = runBlocking { library.koin.get<WritingSettingsStore>().current() }
      assertEquals(
        WritingSettings(
          prompt = "Short improve prompt.",
          connection = ConnectionPick.Chosen(connection.id),
        ),
        stored,
      )
    }
  }

  @Test
  fun blankPromptRefusesSaveAndShowsFieldError() = LiveLibrary.use { library ->
    runComposeUiTest {
      openWritingSettings(library)

      onAllNodes(hasSetTextAction())[0].performTextReplacement("   ")
      onNode(hasText(getString(Res.string.save)) and hasClickAction()).assertIsEnabled().performClick()

      waitFor(hasText(getString(Res.string.writing_prompt_empty_error)))
      val stored = runBlocking { library.koin.get<WritingSettingsStore>().current() }
      assertEquals(WritingSettings(), stored)
    }
  }

  @Test
  fun leavingWithUnsavedChangesAsksAndDiscards() = LiveLibrary.use { library ->
    runSkikoComposeUiTest(Size(PHONE_WIDTH.value, WINDOW_HEIGHT.value)) {
      openWritingSettings(library, width = PHONE_WIDTH)

      onAllNodes(hasSetTextAction())[0].performTextReplacement("Unsaved edit.")
      tap(hasText(getString(Res.string.back_to_settings)) and !isSelectable() and hasClickAction())

      waitFor(hasText(getString(Res.string.discard_writing_settings)))
      tap(hasText(getString(Res.string.discard)) and hasClickAction())
      waitFor(hasText(getString(Res.string.writing_settings)))

      val stored = runBlocking { library.koin.get<WritingSettingsStore>().current() }
      assertEquals(WritingSettings(), stored)
    }
  }

  @Test
  fun connectionPickerShowsTitleAndCurrentChatFirst() = LiveLibrary.use { library ->
    library.created("Editor")
    runComposeUiTest {
      openWritingSettings(library)

      val currentChat = getString(Res.string.connection_pick_current_chat)
      tap(hasText(currentChat) and hasClickAction())
      waitFor(hasText(getString(Res.string.writing_connection_picker_title)))
      val currentChatRow = hasText(currentChat) and hasClickAction() and hasAnyAncestor(isDialog())
      val editorRow = hasText("Editor") and hasClickAction() and hasAnyAncestor(isDialog())
      waitFor(currentChatRow)
      waitFor(editorRow)

      val currentChatTop = onNode(currentChatRow).fetchSemanticsNode().boundsInRoot.top
      val editorTop = onNode(editorRow).fetchSemanticsNode().boundsInRoot.top
      assertTrue(currentChatTop < editorTop, "Expected Current chat ($currentChatTop) above Editor ($editorTop)")
    }
  }
}
