package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ShownBlockStatesTest {
  private val chat = Uuid.random()
  private val status = BlockKind.Html("Status")

  private fun stored(open: Boolean, revision: Long) = ChatDisplayState(
    blockStates = mapOf(status to open),
    blockRevisions = mapOf(status to revision),
  )

  @Test
  fun `a toggle shows in the next frame before the saved states come back`() = runComposeUiTest {
    val saves = mutableListOf<ChatIntent.SetBlockOpen>()
    lateinit var shown: BlockStates
    setContent { shown = rememberShownBlockStates(chat, stored(true, 1)) { saves += it } }
    waitForIdle()
    mainClock.autoAdvance = false
    runOnIdle { shown.toggle(status, defaultOpen = true) }
    mainClock.advanceTimeByFrame()
    assertFalse(shown.isOpen(status, defaultOpen = true))
    assertEquals(status, saves.single().kind)
    assertFalse(saves.single().open)
  }

  @Test
  fun `a reversal survives older emissions even when both saves finished before either read`() = runComposeUiTest {
    var saved by mutableStateOf(stored(true, 1))
    val saves = mutableListOf<ChatIntent.SetBlockOpen>()
    lateinit var shown: BlockStates
    setContent { shown = rememberShownBlockStates(chat, saved) { saves += it } }
    runOnIdle { shown.toggle(status, defaultOpen = true) }
    runOnIdle { shown.toggle(status, defaultOpen = true) }
    runOnIdle {
      saves.first().onSaved(2)
      saves.last().onSaved(3)
    }
    runOnIdle { saved = stored(false, 2) }
    runOnIdle { assertTrue(shown.isOpen(status, defaultOpen = true)) }
    runOnIdle { saved = stored(true, 3) }
    runOnIdle { assertTrue(shown.isOpen(status, defaultOpen = true)) }
    runOnIdle { saved = stored(false, 4) }
    runOnIdle { assertFalse(shown.isOpen(status, defaultOpen = true)) }
  }

  @Test
  fun `a rejected reversal restores the last successful write even before its read arrives`() = runComposeUiTest {
    val saves = mutableListOf<ChatIntent.SetBlockOpen>()
    lateinit var shown: BlockStates
    setContent { shown = rememberShownBlockStates(chat, stored(true, 1)) { saves += it } }
    runOnIdle { shown.toggle(status, defaultOpen = true) }
    runOnIdle { shown.toggle(status, defaultOpen = true) }
    runOnIdle { saves.first().onSaved(2) }
    runOnIdle { saves.last().onSaved(null) }
    runOnIdle { assertFalse(shown.isOpen(status, defaultOpen = true)) }
  }

  @Test
  fun `a rejected write rolls back and unrelated rows still move into place`() = runComposeUiTest {
    fun reply(text: String) = shownMessage(Uuid.random(), false, text, MessageLook.Complete)
    val older = reply("Harbour")
    val newer = reply("Lighthouse")
    val section = reply("<details><summary>Status</summary>Ready</details>")
    var page by mutableStateOf(testChatPage(listOf(older, newer, section)))
    lateinit var save: ChatIntent.SetBlockOpen
    val actions = BubbleActions({}, {}, {}, {}, {}, {}) { save = it }
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        val rendering = remember { MessageRendering() }
        ChatMessages(page, MessageWorkUi.Idle, actions, rememberLazyListState(), rendering = rendering)
      }
    }
    onNodeWithText("Status").performClick()
    onNodeWithText("Ready").assertExists()
    runOnIdle { save.onSaved(null) }
    onNodeWithText("Ready").assertDoesNotExist()
    fun top() = onNode(hasContentDescription("Harbour", substring = true), useUnmergedTree = true)
      .fetchSemanticsNode().boundsInRoot.top
    val before = top()
    mainClock.autoAdvance = false
    runOnIdle { page = page.copy(messages = listOf(newer, older, section)) }
    val positions = List(30) {
      mainClock.advanceTimeByFrame()
      top()
    }
    assertTrue(positions.any { it > before && it < positions.last() }, "$before -> $positions")
  }
}
