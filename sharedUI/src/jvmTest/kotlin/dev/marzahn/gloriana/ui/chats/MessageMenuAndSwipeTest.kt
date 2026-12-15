package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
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
import dev.marzahn.gloriana.ui.resources.message_recall
import dev.marzahn.gloriana.ui.resources.message_recall_character_helper
import dev.marzahn.gloriana.ui.resources.message_recall_user_helper
import dev.marzahn.gloriana.ui.resources.message_select
import dev.marzahn.gloriana.ui.resources.swipe_new
import dev.marzahn.gloriana.ui.resources.swipe_next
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
private val GroupDividerGap = 9.dp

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
    swipes = SwipePlace(2, 3, onLatest = true),
  )

  private class Screen(messages: List<ShownMessage>) {
    var messages by mutableStateOf(messages)
    var display by mutableStateOf(ChatDisplayState())
    var dangerColor by mutableStateOf(Color.Unspecified)
  }

  private fun ComposeUiTest.show(messages: List<ShownMessage> = listOf(greeting, sent, reply)): Screen {
    val screen = Screen(messages)
    val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    val input = ComposerInput(TextFieldState(), emptyList(), emptyFlow())
    setContent {
      val page = testChatPage(messages = screen.messages, display = screen.display)
      val ui = ChatUi(ChatPageState.Shown(page), null, null, MessageWorkUi.Idle)
      Box(Modifier.size(PhoneWidth, 800.dp)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          screen.dangerColor = GlorianaTheme.colors.dangerText
          ChatContent(ui, input, closed, testChatScreenActions(), rememberChatTimes())
        }
      }
    }
    waitForIdle()
    return screen
  }

  private fun text(resource: StringResource) = runBlocking { getString(resource) }

  private fun ComposeUiTest.openMenu(message: ShownMessage) {
    val speaks = SemanticsMatcher("speaks ${message.text}") { node ->
      node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { message.text in it }
    }
    onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and speaks)
      .performSemanticsAction(SemanticsActions.OnLongClick)
    waitForIdle()
  }

  private fun ComposeUiTest.menuItem(label: StringResource) = onNode(hasText(text(label)) and hasClickAction())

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

      val deletePixels = menuItem(Res.string.delete).captureToImage().toPixelMap()
      assertTrue(deletePixels.containsNear(screen.dangerColor), "expected Delete menu row to draw in dangerText")
    }

  @Test
  fun `Draw as and Recall show their helper lines in the message menu`() = runComposeUiTest {
    val screen = show()
    openMenu(reply)
    menuItem(Res.string.message_draw_as).assert(hasText(text(Res.string.draw_as_native_same_as_chat)))
    menuItem(Res.string.message_recall).assert(hasText(text(Res.string.message_recall_character_helper)))

    screen.display = ChatDisplayState(chatOverride = RenderingTier.Web)
    waitForIdle()
    menuItem(Res.string.message_draw_as).assert(hasText(text(Res.string.draw_as_web_same_as_chat)))

    screen.display = ChatDisplayState(messageOverrides = mapOf(reply.id to RenderingTier.Native))
    waitForIdle()
    menuItem(Res.string.message_draw_as).assert(hasText(text(Res.string.draw_as_native_for_message)))

    screen.display = ChatDisplayState(messageOverrides = mapOf(reply.id to RenderingTier.Web))
    waitForIdle()
    menuItem(Res.string.message_draw_as).assert(hasText(text(Res.string.draw_as_web_for_message)))
  }

  @Test
  fun `a user message's Recall helper says it takes messages back to rewrite`() = runComposeUiTest {
    show()
    openMenu(sent)

    menuItem(Res.string.message_recall).assert(hasText(text(Res.string.message_recall_user_helper)))
  }

  @Test
  fun `on the latest reply's last Swipe Next shows New Swipe with add and elsewhere keeps chevron right`() {
    val addPixels = renderRowIcon(Res.drawable.ic_add, enabled = true)
    val chevronEnabled = renderRowIcon(Res.drawable.ic_chevron_right, enabled = true)
    val chevronDisabled = renderRowIcon(Res.drawable.ic_chevron_right, enabled = false)
    assertFalse(pixelsMatch(addPixels, chevronEnabled))

    runComposeUiTest {
      val onlyOne = reply.copy(swipes = SwipePlace(1, 1, onLatest = true))
      val screen = show(listOf(greeting, sent, onlyOne))
      val newSwipePixels = onNodeWithContentDescription(text(Res.string.swipe_new)).captureToImage().toPixelMap()
      assertTrue(pixelsMatch(addPixels, newSwipePixels), "1/1 New Swipe button did not draw ic_add")

      screen.messages = listOf(greeting, sent, reply.copy(swipes = SwipePlace(2, 3, onLatest = true)))
      waitForIdle()
      val nextPixels = onNodeWithContentDescription(text(Res.string.swipe_next)).captureToImage().toPixelMap()
      assertTrue(pixelsMatch(chevronEnabled, nextPixels), "2/3 Next Swipe button did not draw ic_chevron_right")

      val olderLast = reply.copy(swipes = SwipePlace(3, 3, onLatest = false))
      screen.messages = listOf(greeting, olderLast, sent)
      waitForIdle()
      val olderNextPixels = onNodeWithContentDescription(text(Res.string.swipe_next)).captureToImage().toPixelMap()
      assertTrue(pixelsMatch(chevronDisabled, olderNextPixels), "older 3/3 Next button did not draw ic_chevron_right")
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
