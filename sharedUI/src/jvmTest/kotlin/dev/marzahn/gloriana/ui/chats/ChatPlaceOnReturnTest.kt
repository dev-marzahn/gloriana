package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.jump_to_latest
import dev.marzahn.gloriana.ui.resources.message_hide
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val CHAT = "chat"
private const val FRAMES = 60
private val PhoneWidth = 400.dp
private val PhoneHeight = 800.dp

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ChatPlaceOnReturnTest {
  private val jumpToLatest = runBlocking { getString(Res.string.jump_to_latest) }
  private val hide = runBlocking { getString(Res.string.message_hide) }
  private val messages = List(20) { message("Line $it. ".repeat(12)).copy(position = it.toLong()) }
  private val read = messages[14]
  private val later = message("Later.").copy(position = messages.size.toLong())
  private val rendering = MessageRendering()

  private var page by mutableStateOf(testChatPage(messages))
  private var chatShown by mutableStateOf(true)

  private fun message(text: String, look: MessageLook = MessageLook.Complete) =
    shownMessage(Uuid.random(), byUser = false, text = text, look = look)

  @Test
  fun `a chat scrolled up is at the same place from its first frame back`() = runComposeUiTest {
    showChat()
    scrollUp()
    val place = placeOf(read)

    leave()
    comeBack()

    assertStaysAt(place, read)
  }

  @Test
  fun `a chat scrolled up stays put when a message was stored and older ones summarised meanwhile`() =
    runComposeUiTest {
      showChat()
      scrollUp()
      val place = placeOf(read)

      leave()
      page = page.copy(
        messages = messages + later,
        summary = coveredUpTo(messages[17]),
      )
      comeBack()

      assertStaysAt(place, read)
    }

  @Test
  fun `a chat scrolled up inside a reply keeps its place when the reply grew meanwhile`() = runComposeUiTest {
    val reply = message(paragraphs(12), MessageLook.Writing)
    page = page.copy(messages = messages + reply)
    showChat()
    scrollUp()
    val top = placeOf(reply).top

    leave()
    page = page.copy(messages = messages + reply.copy(text = paragraphs(18), look = MessageLook.Complete))
    comeBack()

    assertTopStaysAt(top, reply)
  }

  @Test
  fun `a chat scrolled up inside a reply keeps its place when the reply got shorter meanwhile`() = runComposeUiTest {
    val reply = message(paragraphs(12), MessageLook.Writing)
    page = page.copy(messages = messages + reply)
    showChat()
    scrollUp()
    val top = placeOf(reply).top

    leave()
    page = page.copy(messages = messages + reply.copy(text = paragraphs(11), look = MessageLook.Complete))
    comeBack()

    assertTopStaysAt(top, reply)
  }

  @Test
  fun `a reply first laid out too short to fill the screen is back in its place once it is rendered`() =
    runComposeUiTest {
      val reply = message(paragraphs(12))
      page = page.copy(messages = messages + reply)
      showChat()
      scrollUp()
      val top = placeOf(reply).top

      leave()
      page = page.copy(messages = messages + reply.copy(text = "Paragraph 1. <br>" + "Word<br>".repeat(60)))
      comeBackAndSettle()

      assertTopStaysAt(top, reply)
    }

  @Test
  fun `a chat come back to stays put next time too when the message being read was deleted in between`() =
    runComposeUiTest {
      showChat()
      repeat(2) { scrollUp() }
      leave()
      comeBackAndSettle()

      val deleted = lowestShown()
      page = page.copy(messages = messages - deleted)
      waitForIdle()
      val above = messages[messages.indexOf(deleted) - 2]
      val place = placeOf(above)
      leave()
      page = page.copy(messages = messages - deleted + later)
      comeBack()

      assertStaysAt(place, above)
    }

  @Test
  fun `a message changed after coming back grows from its end as in a chat never left`() = runComposeUiTest {
    showChat()
    repeat(2) { scrollUp() }
    leave()
    comeBackAndSettle()

    val changed = lowestShown()
    val bottom = placeOf(changed).bottom
    hide(changed)
    page = page.copy(
      messages = messages.map { if (it == changed) it.copy(text = it.text + "More words. ".repeat(20)) else it },
    )
    waitForIdle()

    assertEquals(bottom, placeOf(changed).bottom)
  }

  @Test
  fun `a chat scrolled up to its first message stays there when the message being read got shorter meanwhile`() =
    runComposeUiTest {
      val short = messages.take(1)
      val reply = message(paragraphs(14))
      page = page.copy(messages = short + reply)
      showChat()
      repeat(5) { scrollUp() }
      val place = placeOf(short.single())

      leave()
      page = page.copy(messages = short + reply.copy(text = paragraphs(12)))
      comeBack()

      assertStaysAt(place, short.single())
    }

  @Test
  fun `a chat left with the summary divider lowest stays put when the divider moved meanwhile`() = runComposeUiTest {
    val aboveDivider = messages[9]
    page = page.copy(summary = coveredUpTo(aboveDivider))
    showChat()
    scrollUntilDividerIsLowest()
    val place = placeOf(aboveDivider)

    leave()
    page = page.copy(messages = messages + later, summary = coveredUpTo(messages[17]))
    comeBack()

    assertStaysAt(place, aboveDivider)
  }

  @Test
  fun `a chat left at its latest message shows the one stored meanwhile`() = runComposeUiTest {
    showChat()

    leave()
    page = page.copy(messages = messages + later)
    comeBack()

    val list = onNode(hasScrollToIndexAction()).getBoundsInRoot()
    val latest = placeOf(later)
    assertTrue(latest.top >= list.top && latest.bottom <= list.bottom, "$latest is outside the list at $list")
    onNodeWithContentDescription(jumpToLatest).assertDoesNotExist()
  }

  @Test
  fun `a chat back at its latest message because the one being read got shorter shows the one stored next time`() =
    runComposeUiTest {
      val reply = message(paragraphs(12))
      val shorter = reply.copy(text = "Short now.")
      val longer = message("Later. " + paragraphs(14))
      page = page.copy(messages = messages + reply)
      showChat()
      scrollUp()

      leave()
      page = page.copy(messages = messages + shorter)
      comeBackAndSettle()
      onNodeWithContentDescription(jumpToLatest).assertDoesNotExist()

      leave()
      page = page.copy(messages = messages + shorter + longer)
      comeBackAndSettle()

      onNodeWithContentDescription(jumpToLatest).assertDoesNotExist()
      val list = onNode(hasScrollToIndexAction()).getBoundsInRoot()
      assertTrue(placeOf(longer).bottom <= list.bottom)
    }

  @Test
  fun `a chat dragged to the end of its latest reply while that reply grows gets there`() = runComposeUiTest {
    val reply = message(paragraphs(12), MessageLook.Writing)
    page = page.copy(messages = messages + reply)
    showChat()
    val list = onNode(hasScrollToIndexAction())
    list.performTouchInput {
      swipe(Offset(centerX, height * 0.4f), Offset(centerX, height * 0.6f), durationMillis = 1_000)
    }
    waitForIdle()
    onNodeWithContentDescription(jumpToLatest).assertExists()

    list.performTouchInput { down(Offset(centerX, height * 0.9f)) }
    repeat(7) { step ->
      page = page.copy(messages = messages + reply.copy(text = reply.text + " One more line of it.".repeat(step + 1)))
      list.performTouchInput { moveBy(Offset(0f, -height * 0.12f)) }
    }
    list.performTouchInput { up() }
    waitForIdle()

    onNodeWithContentDescription(jumpToLatest).assertDoesNotExist()
  }

  private fun paragraphs(count: Int) =
    (1..count).joinToString("\n\n") { "Paragraph $it. " + "Words keep arriving here. ".repeat(5) }

  private fun ComposeUiTest.showChat() {
    val input = ComposerInput(TextFieldState(), emptyList(), emptyFlow())
    val panel = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    setContent {
      val screens = rememberSaveableStateHolder()
      GlorianaTheme(WidthClass.Compact) {
        Box(Modifier.size(PhoneWidth, PhoneHeight)) {
          if (chatShown) {
            screens.SaveableStateProvider(CHAT) {
              val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = MessageWorkUi.Idle)
              ChatContent(ui, input, panel, testChatScreenActions(), rememberChatTimes(), rendering = rendering)
            }
          }
        }
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.scrollUp() {
    onNode(hasScrollToIndexAction()).performTouchInput {
      swipe(Offset(centerX, height * 0.2f), Offset(centerX, height * 0.8f), durationMillis = 1_000)
    }
    waitForIdle()
    onNodeWithContentDescription(jumpToLatest).assertExists()
  }

  private fun ComposeUiTest.scrollUntilDividerIsLowest() {
    onNode(hasScrollToIndexAction()).performScrollToKey(MessageListRow.Divider.key)
    waitForIdle()
    onNodeWithContentDescription(jumpToLatest).assertExists()
  }

  private fun coveredUpTo(message: ShownMessage) =
    ChatSummaryUi.Empty.copy(snippetCount = 1, lastCoveredPosition = message.position)

  private fun ComposeUiTest.leave() {
    chatShown = false
    waitForIdle()
    onNode(hasScrollToIndexAction()).assertDoesNotExist()
  }

  private fun ComposeUiTest.comeBack() {
    mainClock.autoAdvance = false
    chatShown = true
    mainClock.advanceTimeByFrame()
  }

  private fun ComposeUiTest.comeBackAndSettle() {
    comeBack()
    mainClock.autoAdvance = true
    waitForIdle()
  }

  private fun textOf(message: ShownMessage) =
    hasContentDescription(message.text.substringBefore('.') + ".", substring = true)

  private fun ComposeUiTest.placeOf(message: ShownMessage): DpRect =
    onNode(textOf(message), useUnmergedTree = true).getUnclippedBoundsInRoot()

  private fun ComposeUiTest.lowestShown(): ShownMessage {
    val listBottom = onNode(hasScrollToIndexAction()).getBoundsInRoot().bottom
    return messages.last { message ->
      val laidOut = onAllNodes(textOf(message), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
      laidOut && placeOf(message).top < listBottom
    }
  }

  private fun ComposeUiTest.hide(message: ShownMessage) {
    val actions = onNode(textOf(message)).fetchSemanticsNode().config[SemanticsActions.CustomActions]
    runOnIdle { actions.first { it.label == hide }.action() }
  }

  private fun ComposeUiTest.assertStaysAt(place: DpRect, message: ShownMessage) =
    assertOnEveryFrame(place) { placeOf(message) }

  private fun ComposeUiTest.assertTopStaysAt(top: Dp, message: ShownMessage) =
    assertOnEveryFrame(top) { placeOf(message).top }

  private fun <T> ComposeUiTest.assertOnEveryFrame(expected: T, actual: () -> T) {
    mainClock.autoAdvance = false
    repeat(FRAMES) { frame ->
      assertEquals(expected, actual(), "frame $frame")
      onNodeWithContentDescription(jumpToLatest).assertExists()
      mainClock.advanceTimeByFrame()
    }
  }
}
