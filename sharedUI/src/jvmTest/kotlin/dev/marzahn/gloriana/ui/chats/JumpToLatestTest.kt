package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.jump_to_latest
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class JumpToLatestTest {
  private val messages = List(12) {
    shownMessage(Uuid.random(), it % 2 == 0, "Line $it. ".repeat(12), MessageLook.Complete)
  }

  private fun ComposeUiTest.show(width: Dp, height: Dp) {
    val ui = ChatUi(ChatPageState.Shown(testChatPage(messages)), note = null, ask = null, work = MessageWorkUi.Idle)
    val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    setContent {
      Box(Modifier.size(width, height)) {
        GlorianaTheme(WidthClass.of(width)) {
          ChatContent(
            ui,
            ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
            closed,
            testChatScreenActions(),
            rememberChatTimes(),
          )
        }
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.assertRoundAtTheBottomEndOf(list: DpRect, jump: DpRect) {
    assertEquals(jump.width, jump.height, "the button is as wide as it is tall")
    assertTrue(jump.bottom < list.bottom, "the button $jump runs past the list $list")
    assertTrue(jump.top > list.top + list.height / 2, "the button $jump is not at the bottom of the list $list")
    assertEquals(onNodeWithTag(COMPOSER_FIELD_TAG).getBoundsInRoot().right, jump.right)
  }

  @Test
  fun `on compact, jump to latest is an icon-only circle at bottom end and clicking scrolls to latest`() =
    runComposeUiTest {
      val label = runBlocking { getString(Res.string.jump_to_latest) }
      show(width = 400.dp, height = 800.dp)
      onNodeWithContentDescription(label).assertDoesNotExist()

      repeat(messages.size) { onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() } }
      waitForIdle()

      onNodeWithText(label).assertDoesNotExist()
      val jump = onNodeWithContentDescription(label)
      val listBounds = onNode(hasScrollToIndexAction()).getBoundsInRoot()
      assertRoundAtTheBottomEndOf(listBounds, jump.getBoundsInRoot())

      jump.performClick()
      waitForIdle()
      val lastBounds = onNodeWithText(messages.last().text.trim(), substring = true, useUnmergedTree = true)
        .getBoundsInRoot()
      assertTrue(lastBounds.top >= listBounds.top && lastBounds.bottom <= listBounds.bottom)
      onNodeWithContentDescription(label).assertDoesNotExist()
    }

  @Test
  fun `on expanded, jump to latest sits at the column end, inside the bottom of the list`() = runComposeUiTest {
    val label = runBlocking { getString(Res.string.jump_to_latest) }
    show(width = 1000.dp, height = 600.dp)

    repeat(messages.size) { onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() } }
    waitForIdle()

    assertRoundAtTheBottomEndOf(
      list = onNode(hasScrollToIndexAction()).getBoundsInRoot(),
      jump = onNodeWithContentDescription(label).getBoundsInRoot(),
    )
  }
}
