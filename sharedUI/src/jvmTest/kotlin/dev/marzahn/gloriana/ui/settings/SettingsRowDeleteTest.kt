package dev.marzahn.gloriana.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_connection
import dev.marzahn.gloriana.ui.resources.delete_connection_chats_cleared
import dev.marzahn.gloriana.ui.resources.delete_title
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.snack_deleted
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L
private const val APP_KEY = "app"

@OptIn(ExperimentalTestApi::class)
class SettingsRowDeleteTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitGone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private suspend fun ComposeUiTest.tapDestination(destination: StringResource) =
    tap(hasContentDescription(getString(destination)) and hasClickAction())

  private suspend fun ComposeUiTest.askToDeleteRow(name: String): SemanticsMatcher {
    tap(hasContentDescription(getString(Res.string.more_for, name)))
    tap(hasText(getString(Res.string.delete_connection)) and hasClickAction())
    return hasText(getString(Res.string.delete_title, name)).also { waitFor(it) }
  }

  @Test
  fun aRowsDeleteQuestionOutlivesTheScreenBeingRecreated() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      var composed by mutableStateOf(true)
      setContent {
        val saved = rememberSaveableStateHolder()
        if (composed) saved.SaveableStateProvider(APP_KEY) { library.Show { App() } }
      }
      tapDestination(Res.string.destination_settings)
      val question = askToDeleteRow("Work")

      composed = false
      waitGone(question)
      composed = true

      waitFor(question)
    }
  }

  @Test
  fun leavingSettingsClosesARowsDeleteQuestion() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      setContent { library.Show { App() } }
      tapDestination(Res.string.destination_settings)
      val question = askToDeleteRow("Work")

      tapDestination(Res.string.destination_library)
      tapDestination(Res.string.destination_settings)

      waitFor(hasText("Work"))
      waitGone(question)
    }
  }

  @Test
  fun leavingSettingsMidDeleteStillDeletesAndSaysSo() = LiveLibrary.use { library ->
    runComposeUiTest {
      library.created("Work")
      setContent { library.Show { App() } }
      tapDestination(Res.string.destination_settings)
      askToDeleteRow("Work")

      library.writes.hold()
      tap(hasText(getString(Res.string.delete)) and hasClickAction())
      library.writes.awaitCaught()
      tapDestination(Res.string.destination_library)
      waitForIdle()
      library.writes.release()

      waitFor(hasText(getString(Res.string.snack_deleted, "Work")))
      assertEquals(emptyList(), library.connections())
    }
  }

  @Test
  fun aRowWithNoDefaultToMoveToSaysItsChatsAreLeftWithNoConnection() = LiveLibrary.use { library ->
    runComposeUiTest {
      val work = library.created("Work")
      library.chatsUsing[ChatSetting.Connection to work.id] = 2
      setContent { library.Show { App() } }
      tapDestination(Res.string.destination_settings)
      askToDeleteRow("Work")

      waitFor(hasText(getPluralString(Res.plurals.delete_connection_chats_cleared, 2, 2)))
    }
  }
}
