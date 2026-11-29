package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Greeting
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.inkOf
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.greeting_next
import dev.marzahn.gloriana.ui.resources.picker_back
import dev.marzahn.gloriana.ui.resources.picker_count
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class GreetingReaderTest {
  private val statusBar = 40.dp
  private val navigationBar = 24.dp
  private val second = "The lamp was already lit when she came down the stairs."
  private val character = StartCharacter(Uuid.random(), "Ada", listOf("The tide came in.", second))

  @Test
  fun `the full-screen greeting reader insets the safe area once and its header clears the text`() =
    runComposeUiTest {
      val safeArea = WindowInsets(top = statusBar, bottom = navigationBar)
      setContent {
        Box(Modifier.size(400.dp, 800.dp)) {
          GlorianaTheme(WidthClass.of(400.dp)) {
            GreetingPickerDialog(character, Greeting.First, {}, {}, safeArea)
          }
        }
      }
      onNodeWithText(second, substring = true).performClick()
      waitForIdle()

      val back = onNodeWithContentDescription(runBlocking { getString(Res.string.picker_back) })
        .getUnclippedBoundsInRoot()
      val count = onNodeWithText(runBlocking { getString(Res.string.picker_count, 2, 2) })
        .getUnclippedBoundsInRoot()
      val text = onNodeWithText(second).getUnclippedBoundsInRoot()
      val next = onNodeWithContentDescription(runBlocking { getString(Res.string.greeting_next) })
        .getUnclippedBoundsInRoot()
      val reader = onNode(isRoot() and hasAnyDescendant(hasText(second))).getUnclippedBoundsInRoot()
      val footGap = reader.bottom - next.bottom

      assertOn(16.dp, inkOf(runBlocking { getString(Res.string.picker_back) }).start, "back arrow")
      assertTrue(back.top >= statusBar && back.top < statusBar * 2, "back at ${back.top}, status bar $statusBar")
      assertTrue(text.top >= back.bottom && text.top >= count.bottom, "text at ${text.top}, header ends ${back.bottom}")
      assertTrue(
        footGap >= navigationBar && footGap < navigationBar * 2,
        "the foot ends $footGap above the bottom, navigation bar $navigationBar",
      )
    }
}
