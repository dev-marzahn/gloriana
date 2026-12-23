package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.KeyInjectionScope
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performMultiModalInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyKind
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.commandKeyIsMeta
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.resources.edit_empty
import dev.marzahn.gloriana.ui.resources.hidden_label
import dev.marzahn.gloriana.ui.resources.host_said_closed
import dev.marzahn.gloriana.ui.resources.leave_selection
import dev.marzahn.gloriana.ui.resources.message_continue
import dev.marzahn.gloriana.ui.resources.message_copy
import dev.marzahn.gloriana.ui.resources.message_draw_as
import dev.marzahn.gloriana.ui.resources.message_hide
import dev.marzahn.gloriana.ui.resources.message_more
import dev.marzahn.gloriana.ui.resources.message_not_while_reply
import dev.marzahn.gloriana.ui.resources.message_not_while_written
import dev.marzahn.gloriana.ui.resources.message_recall
import dev.marzahn.gloriana.ui.resources.message_select
import dev.marzahn.gloriana.ui.resources.message_unhide
import dev.marzahn.gloriana.ui.resources.continue_failed_because
import dev.marzahn.gloriana.ui.resources.new_swipe_failed
import dev.marzahn.gloriana.ui.resources.new_swipe_failed_because
import dev.marzahn.gloriana.ui.resources.reason_unreachable
import dev.marzahn.gloriana.ui.resources.reply_failed
import dev.marzahn.gloriana.ui.resources.reply_failed_because
import dev.marzahn.gloriana.ui.resources.reply_to_message
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.selected_count
import dev.marzahn.gloriana.ui.resources.swipe_count_spoken
import dev.marzahn.gloriana.ui.resources.swipe_new
import dev.marzahn.gloriana.ui.resources.swipe_next
import dev.marzahn.gloriana.ui.resources.swipe_previous
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.assertStacked
import dev.marzahn.gloriana.ui.testing.hostSaying
import dev.marzahn.gloriana.ui.testing.touchBounds
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class MessageActionsTest {
  private val width: Dp = 400.dp
  private val longText = "I walk to the window and watch the rain run down the glass. ".repeat(4).trim()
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

  private class Screen(messages: List<ShownMessage>, work: MessageWorkUi, writing: Boolean) {
    var messages by mutableStateOf(messages)
    var work by mutableStateOf(work)
    var writing by mutableStateOf(writing)
    var impersonation by mutableStateOf<LiveImpersonation?>(null)
    val sent = mutableListOf<MessageIntent>()
    var retried = 0
  }

  private fun page(screen: Screen) = testChatPage(
    messages = screen.messages,
    writing = screen.writing,
    impersonation = screen.impersonation,
  )

  private fun actions(screen: Screen) = testChatScreenActions(
    messages = testBubbleActions(
      onRetry = { screen.retried++ },
      on = { screen.sent += it },
    ),
    notes = testNoteActions(onMessage = { screen.sent += it }),
  )

  private fun ComposeUiTest.show(
    messages: List<ShownMessage> = listOf(greeting, sent, reply),
    work: MessageWorkUi = MessageWorkUi.Idle,
    writing: Boolean = false,
    direction: LayoutDirection = LayoutDirection.Ltr,
  ): Screen {
    val screen = Screen(messages, work, writing)
    val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    val input = ComposerInput(TextFieldState(), emptyList(), emptyFlow())
    setContent {
      val ui = ChatUi(ChatPageState.Shown(page(screen)), null, null, screen.work)
      CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Box(Modifier.size(width, 800.dp)) {
          GlorianaTheme(WidthClass.of(width)) {
            ChatContent(ui, input, closed, actions(screen), rememberChatTimes())
          }
        }
      }
    }
    waitForIdle()
    return screen
  }

  private fun text(resource: StringResource, vararg args: Any) = runBlocking { getString(resource, *args) }

  private fun plural(resource: PluralStringResource, count: Int) =
    runBlocking { getPluralString(resource, count, count) }

  private fun speaks(message: ShownMessage) = SemanticsMatcher("speaks ${message.text}") { node ->
    val spoken: List<String> = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
    spoken.any { message.text in it }
  }

  private fun bubble(message: ShownMessage): SemanticsMatcher =
    SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and speaks(message)

  private fun ComposeUiTest.row(message: ShownMessage) = onNode(isToggleable() and speaks(message))

  private fun ComposeUiTest.openMenu(message: ShownMessage) {
    onNode(bubble(message)).performSemanticsAction(SemanticsActions.OnLongClick)
    waitForIdle()
  }

  private fun ComposeUiTest.menuItem(label: StringResource) = onNode(hasText(text(label)) and hasClickAction())

  private fun ComposeUiTest.labelsTop(labels: List<StringResource>) =
    labels.map { onNode(hasText(text(it)) and hasClickAction()).fetchSemanticsNode().boundsInRoot.top }

  @Test
  fun `the latest reply's actions list reads Copy, Edit, Continue, Hide, Select, Recall and Delete in order`() =
    runComposeUiTest {
      show()
      openMenu(reply)

      val order = listOf(
        Res.string.message_copy,
        Res.string.edit,
        Res.string.message_continue,
        Res.string.message_hide,
        Res.string.message_select,
        Res.string.message_recall,
        Res.string.delete,
      )
      val tops = labelsTop(order)
      assertEquals(tops.sorted(), tops)
    }

  private fun ComposeUiTest.replyButton() = onNode(hasText(text(Res.string.reply_to_message)) and hasClickAction())

  @Test
  fun `a user message left with no reply offers Reply clear of it, and Reply writes one`() = runComposeUiTest {
    val screen = show(listOf(greeting, sent))
    assertStacked("the message" to onNode(bubble(sent)).getBoundsInRoot(), "Reply" to replyButton().touchBounds())
    replyButton().performClick()
    assertEquals(1, screen.retried)
  }

  @Test
  fun `Reply goes while a reply is written and once a reply is under the message`() = runComposeUiTest {
    val screen = show(listOf(greeting, sent))
    screen.writing = true
    waitForIdle()
    replyButton().assertDoesNotExist()

    screen.writing = false
    screen.messages = listOf(greeting, sent, reply)
    waitForIdle()
    replyButton().assertDoesNotExist()
  }

  @Test
  fun `Reply goes while the user's next message is written for them, and comes back after`() = runComposeUiTest {
    val screen = show(listOf(greeting, sent))
    screen.impersonation = LiveImpersonation.Writing("I")
    waitForIdle()
    replyButton().assertDoesNotExist()

    screen.impersonation = LiveImpersonation.Written("I walk on.", cutOff = null)
    waitForIdle()
    replyButton().assertExists()
  }

  @Test
  fun `a hidden user message is not sent, so it offers no Reply`() = runComposeUiTest {
    show(listOf(greeting, sent.copy(hidden = true)))
    replyButton().assertDoesNotExist()
  }

  @Test
  fun `selection hides Reply as it hides the composer`() = runComposeUiTest {
    show(listOf(greeting, sent), work = MessageWorkUi.Idle.copy(selection = Selection(setOf(sent.id), sent.id)))
    replyButton().assertDoesNotExist()
  }

  @Test
  fun `on desktop the reached message's More sits after Reply at the end edge, and Reply stays put`() =
    runComposeUiTest {
      show(listOf(greeting, sent))
      val unreached = replyButton().fetchSemanticsNode().boundsInRoot
      onNode(bubble(sent)).performSemanticsAction(SemanticsActions.RequestFocus)
      waitForIdle()

      val bubble = onNode(bubble(sent)).fetchSemanticsNode().boundsInRoot
      val button = replyButton().fetchSemanticsNode().boundsInRoot
      val more = onAllNodesWithContentDescription(text(Res.string.message_more)).fetchSemanticsNodes()
        .map { it.boundsInRoot }
        .single { it.top > bubble.bottom }
      val touchInset = with(density) { ((PlatformMinimumTouchTarget - RowButtonSize) / 2).toPx() }
      assertEquals(unreached, button)
      assertEquals(button.right, more.left - touchInset)
      assertEquals(bubble.right, more.right + touchInset)
      assertEquals(button.center.y, more.center.y)
    }

  @Test
  fun `only the latest Character message offers Continue`() = runComposeUiTest {
    show()
    openMenu(greeting)

    menuItem(Res.string.message_copy).assertExists()
    menuItem(Res.string.message_continue).assertDoesNotExist()
  }

  @Test
  fun `a hidden message offers Unhide and shows that it isn't sent`() = runComposeUiTest {
    val hidden = sent.copy(hidden = true)
    val screen = show(listOf(greeting, hidden, reply))
    onNodeWithText(text(Res.string.hidden_label), useUnmergedTree = true).assertExists()
    openMenu(hidden)

    menuItem(Res.string.message_unhide).performClick()

    assertEquals(MessageIntent.SetHidden(hidden.id, false), screen.sent.last())
  }

  @Test
  fun `a message being written can't be edited or hidden, and says why`() = runComposeUiTest {
    val writing = reply.copy(look = MessageLook.Writing, swipe = ShownSwipe(index = 0, count = 1))
    show(listOf(greeting, sent, writing), writing = true)
    openMenu(writing)

    menuItem(Res.string.message_draw_as).assertIsNotEnabled()
    menuItem(Res.string.edit).assertIsNotEnabled()
    menuItem(Res.string.message_hide).assertIsNotEnabled()
    onAllNodesWithText(text(Res.string.message_not_while_written)).fetchSemanticsNodes().let {
      assertEquals(3, it.size)
    }
  }

  private fun ComposeUiTest.showsOneErrorWithItsReasonAndOneRetry(shownSwipe: Int) {
    val failedSwipe = ChatMessage(
      reply.id,
      position = 2,
      MessageRole.Character,
      null,
      hidden = false,
      Swipe(Uuid.random(), shownSwipe, "", "", SwipeEnd.Failed(logId = null)),
      swipeCount = 2,
      failedNewSwipe = null,
    )
    val live = LiveReply.Failed(
      reply.id,
      ReplyKind.Swipe,
      ReplyFailure.Host(ModelApiError.Unreachable),
      failedConnection,
      logId = null,
    )
    val shown = shownMessages(listOf(failedSwipe), live, swipeShownWhenFailed = shownSwipe)
    show(listOf(greeting, sent) + shown)

    onAllNodes(hasText(text(Res.string.retry)) and hasClickAction()).assertCountEquals(1)
    onAllNodesWithText(text(Res.string.new_swipe_failed), substring = true).assertCountEquals(0)
    val withReason = text(Res.string.reply_failed_because, text(Res.string.reason_unreachable))
    onAllNodesWithText(withReason, substring = true).assertCountEquals(1)
  }

  private fun ComposeUiTest.assertErrorSitsUnderTheActionRow(failure: SideFailure, failed: StringResource) {
    show(listOf(greeting, sent, reply.copy(sideFailure = failure)))
    val headline = text(failed, text(Res.string.reason_unreachable))
    val errorTop = onNodeWithText(headline, useUnmergedTree = true).getBoundsInRoot().top
    val moreBottom = onAllNodesWithContentDescription(text(Res.string.message_more)).fetchSemanticsNodes()
      .map { with(density) { it.boundsInRoot.bottom.toDp() } }
      .filter { it <= errorTop }
      .max()
    val rowBottom = moreBottom + (PlatformMinimumTouchTarget - RowButtonSize) / 2
    assertTrue(errorTop >= rowBottom, "the error at $errorTop reaches into the action row ending at $rowBottom")
  }

  private val failedConnection = testConnection()

  private fun reason(failure: ReplyFailure) = FailureReason.Known(failure, failedConnection)

  @Test
  fun `a failed new Swipe's error sits clear under the action row`() = runComposeUiTest {
    val failure = SideFailure.NewSwipe(reason(ReplyFailure.Host(ModelApiError.Unreachable)), logId = null)
    assertErrorSitsUnderTheActionRow(failure, Res.string.new_swipe_failed_because)
  }

  @Test
  fun `a failed Continue's error sits clear under the action row`() = runComposeUiTest {
    val failure = SideFailure.Continue(reason(ReplyFailure.Host(ModelApiError.Unreachable)), logId = null)
    assertErrorSitsUnderTheActionRow(failure, Res.string.continue_failed_because)
  }

  private fun ComposeUiTest.assertErrorStaysInTheMessageColumn(failure: (FailureReason.Known) -> SideFailure) {
    val message = "The model is overloaded and every worker is busy right now. ".repeat(3).trim()
    val hostError = reason(ReplyFailure.Host(ModelApiError.HostError(503, hostSaying(message))))
    val widest = greeting.copy(text = longText)
    show(listOf(widest, sent, reply.copy(sideFailure = failure(hostError))))
    val bubbleEnd = onNode(bubble(widest)).getUnclippedBoundsInRoot().right
    val saidEnd = onNodeWithText(text(Res.string.host_said_closed, message), useUnmergedTree = true)
      .getUnclippedBoundsInRoot().right
    assertTrue(saidEnd <= bubbleEnd, "the error block ends at $saidEnd, past the widest bubble at $bubbleEnd")
  }

  @Test
  fun `a long message's bubble ends on the gutter and leaves its start free to tell who speaks`() = runComposeUiTest {
    val long = sent.copy(text = longText)
    show(listOf(greeting, long))

    val spoken = onNode(bubble(greeting)).getBoundsInRoot()
    val own = onNode(bubble(long)).getBoundsInRoot()

    assertOn(spoken.left, width - own.right, "the gutter after the user's bubble")
    assertTrue(own.left > spoken.left, "the user's bubble $own fills the column from ${spoken.left}")
  }

  @Test
  fun `a failed new Swipe's error block stays within the message's column`() = runComposeUiTest {
    assertErrorStaysInTheMessageColumn { SideFailure.NewSwipe(it, logId = null) }
  }

  @Test
  fun `a failed Continue's error block stays within the message's column`() = runComposeUiTest {
    assertErrorStaysInTheMessageColumn { SideFailure.Continue(it, logId = null) }
  }

  @Test
  fun `showing the failed new Swipe shows one error with its reason and one Retry`() = runComposeUiTest {
    showsOneErrorWithItsReasonAndOneRetry(shownSwipe = 1)
  }

  @Test
  fun `a Swipe failing on a reply that had already failed shows one error with its reason and one Retry`() =
    runComposeUiTest {
      showsOneErrorWithItsReasonAndOneRetry(shownSwipe = 0)
    }

  @Test
  fun `an older failed Swipe shown beside a new Swipe's failure shows its own error and one Retry`() =
    runComposeUiTest {
      val olderFailed = ChatMessage(
        reply.id,
        position = 2,
        MessageRole.Character,
        null,
        hidden = false,
        Swipe(Uuid.random(), 2, "", "", SwipeEnd.Failed(logId = null)),
        swipeCount = 4,
        failedNewSwipe = null,
      )
      val live = LiveReply.Failed(
        reply.id,
        ReplyKind.Swipe,
        ReplyFailure.Host(ModelApiError.Unreachable),
        failedConnection,
        logId = null,
      )
      show(listOf(greeting, sent) + shownMessages(listOf(olderFailed), live, swipeShownWhenFailed = 1))

      onAllNodes(hasText(text(Res.string.retry)) and hasClickAction()).assertCountEquals(1)
      onAllNodesWithText(text(Res.string.reply_failed), substring = true).assertCountEquals(1)
      onAllNodesWithText(text(Res.string.reason_unreachable), substring = true).assertCountEquals(0)
      val newSwipeFailedWithOrWithoutReason = text(Res.string.new_swipe_failed).removeSuffix(".")
      onAllNodesWithText(newSwipeFailedWithOrWithoutReason, substring = true).assertCountEquals(0)
    }

  @Test
  fun `a reply being written with no text yet can't be copied, and says why`() = runComposeUiTest {
    val writing = reply.copy(text = "", look = MessageLook.Writing, swipe = ShownSwipe(index = 0, count = 1))
    show(listOf(greeting, sent, writing), writing = true)
    onNode(emptyWritingBubble).performSemanticsAction(SemanticsActions.OnLongClick)
    waitForIdle()

    menuItem(Res.string.message_copy)
      .assertIsNotEnabled()
      .assert(hasText(text(Res.string.message_not_while_written)))
  }

  @Test
  fun `the command key with C copies nothing from a reply being written with no text yet`() = runComposeUiTest {
    val writing = reply.copy(text = "", look = MessageLook.Writing, swipe = ShownSwipe(index = 0, count = 1))
    val screen = show(listOf(greeting, sent, writing), writing = true)
    val bubble = onNode(emptyWritingBubble)
    bubble.performSemanticsAction(SemanticsActions.RequestFocus)

    bubble.performKeyInput { withKeyDown(commandKey) { pressKey(Key.C) } }
    waitForIdle()

    assertTrue(screen.sent.none { it is MessageIntent.Copied })
  }

  private val emptyWritingBubble = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and
    hasContentDescription("Ada")

  @Test
  fun `while a reply is written Continue is offered but not available`() = runComposeUiTest {
    show(writing = true)
    openMenu(reply)

    menuItem(Res.string.message_continue).assertIsNotEnabled()
    onNodeWithText(text(Res.string.message_not_while_reply)).assertExists()
  }

  @Test
  fun `the actions list's items send their intents`() = runComposeUiTest {
    val screen = show()
    listOf(
      Res.string.edit to MessageIntent.StartEdit(reply.id),
      Res.string.message_continue to MessageIntent.Continue(reply.id),
      Res.string.message_hide to MessageIntent.SetHidden(reply.id, true),
      Res.string.message_select to MessageIntent.Select(reply.id),
      Res.string.message_recall to MessageIntent.Recall(reply.id),
      Res.string.delete to MessageIntent.AskToDelete(reply.id),
    ).forEach { (label, intent) ->
      openMenu(reply)
      menuItem(label).performClick()
      waitForIdle()
      assertEquals(intent, screen.sent.last())
    }
  }

  @Test
  fun `a screen reader reaches every available action from the bubble`() = runComposeUiTest {
    show(writing = true)
    val actions = onNode(bubble(reply)).fetchSemanticsNode()
      .config[SemanticsActions.CustomActions].map { it.label }

    assertTrue(text(Res.string.message_copy) in actions)
    assertTrue(text(Res.string.message_continue) !in actions, "Continue is unavailable while a reply is written")
  }

  private val editor = hasSetTextAction() and isFocused()

  private fun edit(original: String, typed: String = original, empty: Boolean = false) =
    MessageEdit(sent.id, original, typed, saving = false, empty = empty)

  @Test
  fun `edit in place shows the typed text the view model holds, and Save waits for a change`() = runComposeUiTest {
    val screen = show(work = MessageWorkUi.Idle.copy(editing = edit(sent.text)))
    val save = onNode(hasText(text(Res.string.save)) and hasClickAction())
    save.assertIsNotEnabled()

    onNode(editor).performTextReplacement("Hello again.")
    waitForIdle()
    assertEquals(MessageIntent.Typed("Hello again."), screen.sent.last())
    save.assertIsNotEnabled()

    screen.work = MessageWorkUi.Idle.copy(editing = edit(sent.text, typed = "Hello again."))
    waitForIdle()
    onNode(editor).assertTextEquals("Hello again.")
    save.assertIsEnabled().performClick()
    assertEquals(MessageIntent.SaveEdit, screen.sent.last())
  }

  @Test
  fun `command and Enter saves an edit, Escape twice cancels it`() = runComposeUiTest {
    val screen = show(work = MessageWorkUi.Idle.copy(editing = edit(sent.text, typed = "Hello again.")))
    val field = onNode(editor)
    field.performClick()

    field.performKeyInput { withKeyDown(commandKey) { pressKey(Key.Enter) } }
    assertEquals(MessageIntent.SaveEdit, screen.sent.last())

    field.performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    onNode(isFocused()).performKeyInput { pressKey(Key.Escape) }
    assertEquals(MessageIntent.CancelEdit, screen.sent.last())
  }

  @Test
  fun `an edit saved empty says to delete instead`() = runComposeUiTest {
    show(work = MessageWorkUi.Idle.copy(editing = edit(sent.text, typed = "", empty = true)))

    val saysEmpty = SemanticsMatcher.expectValue(SemanticsProperties.Error, text(Res.string.edit_empty))
    onNode(editor and saysEmpty).assertExists()
  }

  @Test
  fun `in selection each message is a checkbox, the bar counts them, and a tap toggles`() = runComposeUiTest {
    val screen = show(work = MessageWorkUi.Idle.copy(selection = Selection(setOf(reply.id), reply.id)))
    onNodeWithText(plural(Res.plurals.selected_count, 1), useUnmergedTree = true).assertExists()
    val boxes = onAllNodes(isToggleable()).fetchSemanticsNodes()
    assertEquals(3, boxes.size)
    assertEquals(1, boxes.count { it.config[SemanticsProperties.ToggleableState] == ToggleableState.On })

    onAllNodes(isToggleable())[0].performClick()

    assertTrue(screen.sent.last() is MessageIntent.Toggle)
  }

  @Test
  fun `selection hides the composer and the bar's close leaves it`() = runComposeUiTest {
    val screen = show(work = MessageWorkUi.Idle.copy(selection = Selection(setOf(reply.id), reply.id)))
    onNodeWithContentDescription(text(Res.string.leave_selection)).performClick()

    assertEquals(MessageIntent.LeaveSelection, screen.sent.last())
  }

  @Test
  fun `the bar acts on the selection`() = runComposeUiTest {
    val screen = show(work = MessageWorkUi.Idle.copy(selection = Selection(setOf(sent.id, reply.id), reply.id)))
    onNode(hasContentDescription(text(Res.string.message_hide)) and hasClickAction()).performClick()
    assertEquals(MessageIntent.HideSelected(true), screen.sent.last())

    onNode(hasContentDescription(text(Res.string.delete)) and hasClickAction()).performClick()
    assertEquals(MessageIntent.AskToDeleteSelected, screen.sent.last())
  }

  @Test
  fun `the Swipe control counts the shown Swipe and steps either way`() = runComposeUiTest {
    val screen = show()
    onNodeWithContentDescription(text(Res.string.swipe_count_spoken, 2, 3), useUnmergedTree = true).assertExists()

    onNodeWithContentDescription(text(Res.string.swipe_previous)).performClick()
    assertEquals(MessageIntent.ShowSwipe(reply.id, 0), screen.sent.last())

    onNodeWithContentDescription(text(Res.string.swipe_next)).performClick()
    assertEquals(MessageIntent.ShowSwipe(reply.id, 2), screen.sent.last())
  }

  @Test
  fun `on the last Swipe of the latest reply Next makes a new one, but not while a reply is written`() =
    runComposeUiTest {
      val last = reply.copy(swipe = ShownSwipe(index = 2, count = 3))
      val screen = show(listOf(greeting, sent, last))
      onNodeWithContentDescription(text(Res.string.swipe_new)).performClick()
      assertEquals(MessageIntent.NewSwipe(last.id), screen.sent.last())

      screen.writing = true
      waitForIdle()
      onNodeWithContentDescription(text(Res.string.swipe_new)).assertIsNotEnabled()
    }

  @Test
  fun `a multi-Swipe greeting as the last message switches but never makes a new one`() = runComposeUiTest {
    val multiGreeting = greeting.copy(
      swipe = ShownSwipe(index = 1, count = 2),
      swipeControl = SwipeControlMode.SwitchOnly,
    )
    show(listOf(multiGreeting))

    onNodeWithContentDescription(text(Res.string.swipe_previous)).assertIsEnabled()
    onNodeWithContentDescription(text(Res.string.swipe_next)).assertIsNotEnabled()
    onNodeWithContentDescription(text(Res.string.swipe_new)).assertDoesNotExist()
  }

  @Test
  fun `an older multi-Swipe Character message shows no Swipe control and ignores arrow keys`() = runComposeUiTest {
    val older = shownMessage(
      Uuid.random(),
      byUser = false,
      text = "Earlier reply.",
      look = MessageLook.Complete,
      swipe = ShownSwipe(index = 1, count = 3),
    )
    val latest = reply.copy(swipe = ShownSwipe(index = 1, count = 3))
    val screen = show(listOf(greeting, older, sent, latest))

    onAllNodesWithContentDescription(text(Res.string.swipe_previous)).assertCountEquals(1)
    onNodeWithContentDescription(text(Res.string.swipe_count_spoken, 2, 3), useUnmergedTree = true).assertExists()

    val olderBubble = onNode(bubble(older))
    olderBubble.performSemanticsAction(SemanticsActions.RequestFocus)
    olderBubble.performKeyInput {
      pressKey(Key.DirectionLeft)
      pressKey(Key.DirectionRight)
    }
    assertTrue(screen.sent.isEmpty(), "arrow keys on an older multi-Swipe reply sent ${screen.sent}")

    val latestBubble = onNode(bubble(latest))
    latestBubble.performSemanticsAction(SemanticsActions.RequestFocus)
    latestBubble.performKeyInput { pressKey(Key.DirectionLeft) }
    assertEquals(MessageIntent.ShowSwipe(latest.id, 0), screen.sent.last())
  }

  @Test
  fun `dragging the bubble sideways leaves the shown Swipe unchanged`() = runComposeUiTest {
    val screen = show()
    val bubble = onNode(bubble(reply))

    bubble.performTouchInput { swipeRight(startX = left + 4f, endX = right - 4f, durationMillis = 200) }
    waitForIdle()
    bubble.performTouchInput { swipeLeft(startX = right - 4f, endX = left + 4f, durationMillis = 200) }
    waitForIdle()

    assertTrue(screen.sent.isEmpty(), "sideways drag over a multi-Swipe reply sent ${screen.sent}")
  }

  @Test
  fun `arrow keys on a focused bubble step the Swipe`() = runComposeUiTest {
    val screen = show()
    val bubble = onNode(bubble(reply))
    bubble.performSemanticsAction(SemanticsActions.RequestFocus)

    bubble.performKeyInput { pressKey(Key.DirectionLeft) }
    assertEquals(MessageIntent.ShowSwipe(reply.id, 0), screen.sent.last())
  }

  @Test
  fun `in a right-to-left layout the arrow toward the start steps back`() = runComposeUiTest {
    val screen = show(direction = LayoutDirection.Rtl)
    val bubble = onNode(bubble(reply))
    bubble.performSemanticsAction(SemanticsActions.RequestFocus)

    bubble.performKeyInput { pressKey(Key.DirectionRight) }
    assertEquals(MessageIntent.ShowSwipe(reply.id, 0), screen.sent.last())

    bubble.performKeyInput { pressKey(Key.DirectionLeft) }
    assertEquals(MessageIntent.ShowSwipe(reply.id, 2), screen.sent.last())
  }

  private val commandKey = if (commandKeyIsMeta) Key.MetaLeft else Key.CtrlLeft

  @Test
  fun `a right-click opens the actions list where the pointer is`() = runComposeUiTest {
    show()
    val topBubble = onNode(bubble(greeting))
    val topClicked = topBubble.fetchSemanticsNode().boundsInWindow.let { Offset(it.left + 12f, it.bottom - 4f) }

    topBubble.performMouseInput { rightClick(Offset(12f, height - 4f)) }
    waitForIdle()

    val copy = menuItem(Res.string.message_copy).fetchSemanticsNode().boundsInWindow
    assertTrue(copy.top >= topClicked.y - 1f, "the list hangs from the pointer, not above it")
    assertTrue(copy.left >= topClicked.x - 1f, "the list starts at the pointer")

    menuItem(Res.string.message_copy).performClick()
    waitForIdle()

    val latestBubble = onNode(bubble(reply))
    val latestClicked = latestBubble.fetchSemanticsNode().boundsInWindow.let { Offset(it.left + 12f, it.bottom - 4f) }

    latestBubble.performMouseInput { rightClick(Offset(12f, height - 4f)) }
    waitForIdle()

    val latestCopy = menuItem(Res.string.message_copy).fetchSemanticsNode().boundsInWindow
    assertTrue(
      latestCopy.left in (latestClicked.x - 1f)..(latestClicked.x + 16f),
      "the latest reply's menu anchors horizontally at the pointer (${latestClicked.x}), got ${latestCopy.left}",
    )
  }

  @Test
  fun `Enter, Menu and Shift+F10 on a focused bubble open its actions list`() = runComposeUiTest {
    show()
    val bubble = onNode(bubble(reply))
    listOf<KeyInjectionScope.() -> Unit>(
      { pressKey(Key.Enter) },
      { pressKey(Key.Menu) },
      { withKeyDown(Key.ShiftLeft) { pressKey(Key.F10) } },
    ).forEach { keys ->
      bubble.performSemanticsAction(SemanticsActions.RequestFocus)
      bubble.performKeyInput(keys)
      waitForIdle()
      menuItem(Res.string.message_copy).performClick()
      waitForIdle()
      menuItem(Res.string.message_copy).assertDoesNotExist()
    }
  }

  @Test
  fun `the command key with C copies the focused message`() = runComposeUiTest {
    val screen = show()
    val bubble = onNode(bubble(reply))
    bubble.performSemanticsAction(SemanticsActions.RequestFocus)

    bubble.performKeyInput { withKeyDown(commandKey) { pressKey(Key.C) } }
    waitForIdle()

    assertEquals(MessageIntent.Copied(CopiedText.OneMessage), screen.sent.last())
  }

  @Test
  fun `Shift-click selects through and a command-click toggles, whether or not selection is on`() =
    runComposeUiTest {
      val screen = show()
      onNode(bubble(greeting)).clickHolding(commandKey)
      assertEquals(MessageIntent.Toggle(greeting.id), screen.sent.last())
      onNode(bubble(reply)).clickHolding(Key.ShiftLeft)
      assertEquals(MessageIntent.SelectThrough(reply.id), screen.sent.last())

      screen.work = MessageWorkUi.Idle.copy(selection = Selection(setOf(greeting.id), greeting.id))
      waitForIdle()
      row(reply).clickHolding(Key.ShiftLeft)
      assertEquals(MessageIntent.SelectThrough(reply.id), screen.sent.last())
      row(sent).clickHolding(commandKey)
      assertEquals(MessageIntent.Toggle(sent.id), screen.sent.last())
      row(sent).performMouseInput { click() }
      assertEquals(MessageIntent.Toggle(sent.id), screen.sent.last())
    }

  @Test
  fun `after a Shift-click, Enter on another row toggles it`() = runComposeUiTest {
    val screen = show(work = MessageWorkUi.Idle.copy(selection = Selection(setOf(greeting.id), greeting.id)))
    row(reply).clickHolding(Key.ShiftLeft)
    assertEquals(MessageIntent.SelectThrough(reply.id), screen.sent.last())

    val other = row(sent)
    other.performSemanticsAction(SemanticsActions.RequestFocus)
    other.performKeyInput { pressKey(Key.Enter) }
    waitForIdle()

    assertEquals(MessageIntent.Toggle(sent.id), screen.sent.last())
  }

  @Test
  fun `in selection Space toggles, the command key with A selects all and Escape leaves`() = runComposeUiTest {
    val screen = show(work = MessageWorkUi.Idle.copy(selection = Selection(setOf(reply.id), reply.id)))
    val row = row(greeting)
    row.performSemanticsAction(SemanticsActions.RequestFocus)

    row.performKeyInput { pressKey(Key.Spacebar) }
    assertEquals(MessageIntent.Toggle(greeting.id), screen.sent.last())
    row.performKeyInput { withKeyDown(commandKey) { pressKey(Key.A) } }
    assertEquals(MessageIntent.SelectAll, screen.sent.last())
    row.performKeyInput { pressKey(Key.Escape) }
    assertEquals(MessageIntent.LeaveSelection, screen.sent.last())
  }

  private fun SemanticsNodeInteraction.clickHolding(key: Key) {
    performMultiModalInput {
      key { keyDown(key) }
      mouse { click() }
      key { keyUp(key) }
    }
  }
}
