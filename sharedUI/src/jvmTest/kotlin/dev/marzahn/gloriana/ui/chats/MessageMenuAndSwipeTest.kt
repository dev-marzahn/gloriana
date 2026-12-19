package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.draw_as_native_for_message
import dev.marzahn.gloriana.ui.resources.draw_as_native_same_as_chat
import dev.marzahn.gloriana.ui.resources.draw_as_web_for_message
import dev.marzahn.gloriana.ui.resources.draw_as_web_same_as_chat
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.resources.ic_add
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.message_continue
import dev.marzahn.gloriana.ui.resources.message_copy
import dev.marzahn.gloriana.ui.resources.message_draw_as
import dev.marzahn.gloriana.ui.resources.message_fork
import dev.marzahn.gloriana.ui.resources.message_hide
import dev.marzahn.gloriana.ui.resources.message_more
import dev.marzahn.gloriana.ui.resources.message_recall
import dev.marzahn.gloriana.ui.resources.message_recall_character_helper
import dev.marzahn.gloriana.ui.resources.message_recall_user_helper
import dev.marzahn.gloriana.ui.resources.message_select
import dev.marzahn.gloriana.ui.resources.run_scripts_in_chat
import dev.marzahn.gloriana.ui.resources.swipe_count_spoken
import dev.marzahn.gloriana.ui.resources.swipe_new
import dev.marzahn.gloriana.ui.resources.swipe_next
import dev.marzahn.gloriana.ui.resources.swipe_previous
import dev.marzahn.gloriana.ui.testing.containsNear
import dev.marzahn.gloriana.ui.testing.pixelsMatch
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val PhoneWidth = 400.dp
private const val PHONE_WINDOW_WIDTH_DP = 412
private const val PHONE_WINDOW_HEIGHT_DP = 800
private val PhoneWindowSize = DpSize(PHONE_WINDOW_WIDTH_DP.dp, PHONE_WINDOW_HEIGHT_DP.dp)
private val CompactGutter = 16.dp
private val GroupDividerGap = 9.dp
private val TouchTargetMin = 48.dp

@OptIn(ExperimentalTestApi::class)
class MessageMenuAndSwipeTest {
  private val greeting =
    shownMessage(Uuid.random(), byUser = false, text = "Good evening.", look = MessageLook.Complete)
  private val sent = shownMessage(Uuid.random(), byUser = true, text = "Hello.", look = MessageLook.Complete)
  private val reply = shownMessage(
    Uuid.random(),
    byUser = false,
    text = "Mira looks up.",
    look = MessageLook.Complete,
    swipe = ShownSwipe(index = 1, count = 3),
    swipeControl = SwipeControlMode.SwitchOrNew,
  )

  private class Screen(messages: List<ShownMessage>) {
    var messages by mutableStateOf(messages)
    var display by mutableStateOf(ChatDisplayState())
    var dangerColor by mutableStateOf(Color.Unspecified)
  }

  private fun ComposeUiTest.show(
    messages: List<ShownMessage> = listOf(greeting, sent, reply),
    windowSize: DpSize = DpSize(PhoneWidth, 800.dp),
    onMessage: (MessageIntent) -> Unit = {},
  ): Screen {
    val screen = Screen(messages)
    val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    val input = ComposerInput(TextFieldState(), emptyList(), emptyFlow())
    setContent {
      val page = testChatPage(messages = screen.messages, display = screen.display)
      val ui = ChatUi(ChatPageState.Shown(page), null, null, MessageWorkUi.Idle)
      Box(Modifier.size(windowSize)) {
        GlorianaTheme(WidthClass.of(windowSize.width)) {
          screen.dangerColor = GlorianaTheme.colors.dangerText
          ChatContent(
            ui,
            input,
            closed,
            testChatScreenActions(messages = testBubbleActions(on = onMessage)),
            rememberChatTimes(),
          )
        }
      }
    }
    waitForIdle()
    return screen
  }

  private fun text(resource: StringResource) = runBlocking { getString(resource) }

  private fun bubbleMatcher(message: ShownMessage) =
    SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and SemanticsMatcher("speaks ${message.text}") { node ->
      node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { message.text in it }
    }

  private fun ComposeUiTest.openMenu(message: ShownMessage) {
    onNode(bubbleMatcher(message)).performSemanticsAction(SemanticsActions.OnLongClick)
    waitForIdle()
  }

  private fun ComposeUiTest.menuItem(label: StringResource) = onNode(hasText(text(label)) and hasClickAction())

  @HeavyScreenshot
  @Test
  fun `the latest reply's menu groups its nine actions with dividers and sets Delete apart in danger color`() =
    runComposeUiTest {
      val screen = show()
      openMenu(reply)

      val order = listOf(
        Res.string.message_copy,
        Res.string.edit,
        Res.string.message_continue,
        Res.string.message_draw_as,
        Res.string.message_hide,
        Res.string.message_select,
        Res.string.message_fork,
        Res.string.message_recall,
        Res.string.delete,
      )
      val bounds = order.associateWith { menuItem(it).getBoundsInRoot() }
      val tops = order.map { bounds.getValue(it).top }
      assertEquals(tops.sorted(), tops)

      assertEquals(0.dp, bounds.getValue(Res.string.edit).top - bounds.getValue(Res.string.message_copy).bottom)
      assertEquals(
        GroupDividerGap,
        bounds.getValue(Res.string.message_draw_as).top - bounds.getValue(Res.string.message_continue).bottom,
      )
      assertEquals(
        GroupDividerGap,
        bounds.getValue(Res.string.message_fork).top - bounds.getValue(Res.string.message_select).bottom,
      )
      assertEquals(
        0.dp,
        bounds.getValue(Res.string.message_recall).top - bounds.getValue(Res.string.message_fork).bottom,
      )
      assertEquals(
        GroupDividerGap,
        bounds.getValue(Res.string.delete).top - bounds.getValue(Res.string.message_recall).bottom,
      )

      onAllNodes(hasText(text(Res.string.run_scripts_in_chat))).assertCountEquals(0)

      val deletePixels = menuItem(Res.string.delete).captureToImage().toPixelMap()
      assertTrue(deletePixels.containsNear(screen.dangerColor), "expected Delete menu row to draw in dangerText")
    }

  @HeavyUi
  @Test
  fun `Draw as and Recall show their helper lines without lone-word lines on a 412 dp phone`() =
    runDesktopComposeUiTest(width = PHONE_WINDOW_WIDTH_DP, height = PHONE_WINDOW_HEIGHT_DP) {
      val screen = show(windowSize = PhoneWindowSize)
      openMenu(reply)
      assertHelperLines(
        itemLabel = Res.string.message_recall,
        expectedResource = Res.string.message_recall_character_helper,
        expectedLines = 2,
      )
      assertHelperLines(Res.string.message_draw_as, Res.string.draw_as_native_same_as_chat, expectedLines = 1)

      screen.display = ChatDisplayState(chatOverride = RenderingTier.Web)
      waitForIdle()
      assertHelperLines(Res.string.message_draw_as, Res.string.draw_as_web_same_as_chat, expectedLines = 1)

      screen.display = ChatDisplayState(messageOverrides = mapOf(reply.id to RenderingTier.Native))
      waitForIdle()
      assertHelperLines(Res.string.message_draw_as, Res.string.draw_as_native_for_message, expectedLines = 1)

      screen.display = ChatDisplayState(messageOverrides = mapOf(reply.id to RenderingTier.Web))
      waitForIdle()
      assertHelperLines(Res.string.message_draw_as, Res.string.draw_as_web_for_message, expectedLines = 1)
    }

  @HeavyUi
  @Test
  fun `a user message's Recall helper says it takes messages back to rewrite on two balanced lines`() =
    runDesktopComposeUiTest(width = PHONE_WINDOW_WIDTH_DP, height = PHONE_WINDOW_HEIGHT_DP) {
      show(windowSize = PhoneWindowSize)
      openMenu(sent)
      assertHelperLines(
        itemLabel = Res.string.message_recall,
        expectedResource = Res.string.message_recall_user_helper,
        expectedLines = 2,
      )
    }

  @HeavyUi
  @Test
  fun `a long press near the start edge opens the message menu inside both gutters`() =
    runDesktopComposeUiTest(width = PHONE_WINDOW_WIDTH_DP, height = PHONE_WINDOW_HEIGHT_DP) {
      show(windowSize = PhoneWindowSize)
      onNode(bubbleMatcher(reply)).performTouchInput { longClick(Offset(4f, centerY)) }
      waitForIdle()
      val startBounds = menuItem(Res.string.message_copy).getBoundsInRoot()
      val maxRight = PhoneWindowSize.width - CompactGutter
      assertTrue(startBounds.left >= CompactGutter, "expected left >= $CompactGutter, was ${startBounds.left}")
      assertTrue(startBounds.right <= maxRight, "expected right <= $maxRight, was ${startBounds.right}")
    }

  @HeavyUi
  @Test
  fun `a long press near the end edge opens the message menu inside both gutters`() =
    runDesktopComposeUiTest(width = PHONE_WINDOW_WIDTH_DP, height = PHONE_WINDOW_HEIGHT_DP) {
      show(windowSize = PhoneWindowSize)
      onNode(bubbleMatcher(sent)).performTouchInput { longClick(Offset(width - 4f, centerY)) }
      waitForIdle()
      val endBounds = menuItem(Res.string.message_copy).getBoundsInRoot()
      val maxRight = PhoneWindowSize.width - CompactGutter
      assertTrue(endBounds.left >= CompactGutter, "expected left >= $CompactGutter, was ${endBounds.left}")
      assertTrue(endBounds.right <= maxRight, "expected right <= $maxRight, was ${endBounds.right}")
    }

  private fun ComposeUiTest.assertHelperLines(
    itemLabel: StringResource,
    expectedResource: StringResource,
    expectedLines: Int,
  ) {
    val label = text(itemLabel)
    val expectedText = text(expectedResource)
    menuItem(itemLabel).assert(hasText(expectedText))
    val layouts = mutableListOf<TextLayoutResult>()
    onNode(hasText(expectedText) and hasAnySibling(hasText(label)), useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val helperLayout = layouts.single()
    assertEquals(expectedLines, helperLayout.lineCount, "unexpected line count for '$expectedText'")
    for (line in 0 until helperLayout.lineCount) {
      val lineText = expectedText.substring(helperLayout.getLineStart(line), helperLayout.getLineEnd(line)).trim()
      val words = lineText.split(Regex("\\s+")).filter { it.isNotEmpty() }
      assertTrue(words.size >= 2, "lone-word line '$lineText' in '$expectedText'")
    }
  }

  @HeavyScreenshot
  @Test
  fun `on the latest reply's last Swipe Next shows New Swipe with add and elsewhere keeps chevron right`() {
    val addPixels = renderRowIcon(Res.drawable.ic_add, enabled = true)
    val chevronEnabled = renderRowIcon(Res.drawable.ic_chevron_right, enabled = true)
    val chevronDisabled = renderRowIcon(Res.drawable.ic_chevron_right, enabled = false)
    assertFalse(pixelsMatch(addPixels, chevronEnabled))

    runComposeUiTest {
      val onlyOne = reply.copy(swipe = ShownSwipe(index = 0, count = 1))
      val screen = show(listOf(greeting, sent, onlyOne))
      val newSwipePixels = onNodeWithContentDescription(text(Res.string.swipe_new)).captureToImage().toPixelMap()
      assertTrue(pixelsMatch(addPixels, newSwipePixels), "1/1 New Swipe button did not draw ic_add")

      screen.messages = listOf(greeting, sent, reply.copy(swipe = ShownSwipe(index = 1, count = 3)))
      waitForIdle()
      val nextPixels = onNodeWithContentDescription(text(Res.string.swipe_next)).captureToImage().toPixelMap()
      assertTrue(pixelsMatch(chevronEnabled, nextPixels), "2/3 Next Swipe button did not draw ic_chevron_right")

      val greetingLast = greeting.copy(
        swipe = ShownSwipe(index = 2, count = 3),
        swipeControl = SwipeControlMode.SwitchOnly,
      )
      screen.messages = listOf(greetingLast)
      waitForIdle()
      val greetingNextPixels = onNodeWithContentDescription(text(Res.string.swipe_next)).captureToImage().toPixelMap()
      assertTrue(
        pixelsMatch(chevronDisabled, greetingNextPixels),
        "greeting 3/3 Next button did not draw ic_chevron_right",
      )
    }
  }

  @HeavyUi
  @Test
  fun `the last reply's action row spaces Swipe controls and More 8 dp apart with 48 dp touch targets on compact`() =
    runComposeUiTest {
      val intents = mutableListOf<MessageIntent>()
      show(onMessage = intents::add)

      val previous = onNodeWithContentDescription(text(Res.string.swipe_previous))
      val count = onNodeWithContentDescription(runBlocking { getString(Res.string.swipe_count_spoken, 2, 3) })
      val next = onNodeWithContentDescription(text(Res.string.swipe_next))
      val more = onNodeWithContentDescription(text(Res.string.message_more))

      val previousBounds = previous.getBoundsInRoot()
      val countBounds = count.getBoundsInRoot()
      val nextBounds = next.getBoundsInRoot()
      val moreBounds = more.getBoundsInRoot()

      assertEquals(CompactGutter, previousBounds.left)
      assertEquals(RowButtonSize, previousBounds.width)
      assertEquals(RowButtonSize, nextBounds.width)
      assertEquals(RowButtonSize, moreBounds.width)
      assertEquals(8.dp, countBounds.left - previousBounds.right)
      assertEquals(8.dp, nextBounds.left - countBounds.right)
      assertEquals(8.dp, moreBounds.left - nextBounds.right)
      assertEquals(40.dp, (moreBounds.left + moreBounds.right) / 2 - (nextBounds.left + nextBounds.right) / 2)

      listOf(previous, next, more).forEach { node ->
        val semantics = node.fetchSemanticsNode()
        val touch = semantics.touchBoundsInRoot
        with(semantics.layoutInfo.density) {
          assertTrue(touch.width.toDp() >= TouchTargetMin, "touch width ${touch.width.toDp()} < $TouchTargetMin")
          assertTrue(touch.height.toDp() >= TouchTargetMin, "touch height ${touch.height.toDp()} < $TouchTargetMin")
        }
      }

      val density = previous.fetchSemanticsNode().layoutInfo.density
      val midY = with(density) { ((previousBounds.top + previousBounds.bottom) / 2).toPx() }
      onRoot().performTouchInput { click(Offset(with(density) { (previousBounds.left - 6.dp).toPx() }, midY)) }
      waitForIdle()
      assertEquals(listOf<MessageIntent>(MessageIntent.ShowSwipe(reply.id, 0)), intents)

      onRoot().performTouchInput { click(Offset(with(density) { (nextBounds.right + 2.dp).toPx() }, midY)) }
      waitForIdle()
      assertEquals(
        listOf<MessageIntent>(MessageIntent.ShowSwipe(reply.id, 0), MessageIntent.ShowSwipe(reply.id, 2)),
        intents,
      )

      onRoot().performTouchInput { click(Offset(with(density) { (moreBounds.left - 2.dp).toPx() }, midY)) }
      waitForIdle()
      menuItem(Res.string.message_copy).assertExists()
    }

  @HeavyUi
  @Test
  fun `SwipeControl on its own lays out icon buttons at drawn width with 8 dp gaps and 48 dp touch targets`() =
    runComposeUiTest {
      val page = testChatPage(messages = listOf(greeting, sent, reply))
      val context = BubbleContext("Mira", page, MessageWorkUi.Idle, PhoneWidth, reply.id, testBubbleActions(), {})
      val moves = SwipeMoves(reply, SwipeControlMode.SwitchOrNew, context, switchable = true)
      setContent {
        GlorianaTheme(WidthClass.Compact) {
          SwipeControl(moves)
        }
      }
      waitForIdle()

      val previous = onNodeWithContentDescription(text(Res.string.swipe_previous))
      val count = onNodeWithContentDescription(runBlocking { getString(Res.string.swipe_count_spoken, 2, 3) })
      val next = onNodeWithContentDescription(text(Res.string.swipe_next))

      val previousBounds = previous.getBoundsInRoot()
      val countBounds = count.getBoundsInRoot()
      val nextBounds = next.getBoundsInRoot()

      assertEquals(RowButtonSize, previousBounds.width)
      assertEquals(RowButtonSize, nextBounds.width)
      assertEquals(8.dp, countBounds.left - previousBounds.right)
      assertEquals(8.dp, nextBounds.left - countBounds.right)

      listOf(previous, next).forEach { node ->
        val semantics = node.fetchSemanticsNode()
        val touch = semantics.touchBoundsInRoot
        with(semantics.layoutInfo.density) {
          assertTrue(touch.width.toDp() >= TouchTargetMin, "touch width ${touch.width.toDp()} < $TouchTargetMin")
          assertTrue(touch.height.toDp() >= TouchTargetMin, "touch height ${touch.height.toDp()} < $TouchTargetMin")
        }
      }
    }

  private fun renderRowIcon(icon: DrawableResource, enabled: Boolean): PixelMap {
    lateinit var captured: PixelMap
    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          GlorianaIconButton(icon, "icon", {}, enabled = enabled, size = RowButtonSize)
        }
      }
      waitForIdle()
      captured = onNodeWithContentDescription("icon").captureToImage().toPixelMap()
    }
    return captured
  }
}
