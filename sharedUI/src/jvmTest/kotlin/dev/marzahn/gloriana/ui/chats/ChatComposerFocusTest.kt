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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.components.LocalImeVisible
import dev.marzahn.gloriana.ui.components.WindowFocusHost
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.composer_send
import dev.marzahn.gloriana.ui.resources.composer_stop
import dev.marzahn.gloriana.ui.resources.message_copy
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ChatComposerFocusTest {
  private fun text(resource: StringResource) = runBlocking { getString(resource) }

  private fun ComposeUiTest.composerInput() =
    onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(COMPOSER_FIELD_TAG)))

  private fun ComposeUiTest.showInFocusHost(
    page: ChatPage,
    composerActions: ComposerActions,
    modalOpen: () -> Boolean = { false },
  ) {
    val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = MessageWorkUi.Idle)
    val draft = TextFieldState("Draft")
    setContent {
      WindowFocusHost { host ->
        Box(Modifier.size(400.dp, 800.dp).then(host)) {
          GlorianaTheme(WidthClass.Compact) {
            ChatContent(
              ui,
              ComposerInput(draft, emptyList(), emptyFlow()),
              PanelPlace(standingOpen = false, modalOpen = modalOpen(), subpage = null),
              testChatScreenActions.copy(composer = composerActions),
              rememberChatTimes(),
            )
          }
        }
      }
    }
  }

  @Test
  fun openingAMessageMenuLeavesTheComposerUnfocusedAndClosingKeepsItUnfocused() = runComposeUiTest {
    val page = testChatPage(
      listOf(shownMessage(Uuid.random(), byUser = false, text = "Hello there.", look = MessageLook.Complete)),
    )
    val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = MessageWorkUi.Idle)
    val draft = TextFieldState("Draft")
    setContent {
      Box(Modifier.size(400.dp, 800.dp)) {
        GlorianaTheme(WidthClass.Compact) {
          ChatContent(
            ui,
            ComposerInput(draft, emptyList(), emptyFlow()),
            PanelPlace(standingOpen = false, modalOpen = false, subpage = null),
            testChatScreenActions,
            rememberChatTimes(),
          )
        }
      }
    }

    val composer = composerInput()
    composer.performClick()
    composer.assertIsFocused()

    onNodeWithContentDescription("Hello there.", substring = true)
      .performSemanticsAction(SemanticsActions.OnLongClick)
    waitForIdle()
    composer.assertIsNotFocused()

    onNodeWithText(text(Res.string.message_copy)).performClick()
    waitForIdle()
    composer.assertIsNotFocused()
  }

  @Test
  fun closingTheSoftKeyboardLeavesTheComposerUnfocused() = runComposeUiTest {
    var imeVisible by mutableStateOf(false)
    val page = testChatPage(
      listOf(shownMessage(Uuid.random(), byUser = false, text = "Hello there.", look = MessageLook.Complete)),
    )
    val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = MessageWorkUi.Idle)
    val draft = TextFieldState("Draft")
    setContent {
      WindowFocusHost { host ->
        CompositionLocalProvider(LocalImeVisible provides imeVisible) {
          Box(Modifier.size(400.dp, 800.dp).then(host)) {
            GlorianaTheme(WidthClass.Compact) {
              ChatContent(
                ui,
                ComposerInput(draft, emptyList(), emptyFlow()),
                PanelPlace(standingOpen = false, modalOpen = false, subpage = null),
                testChatScreenActions,
                rememberChatTimes(),
              )
            }
          }
        }
      }
    }

    val composer = composerInput()
    composer.performClick()
    composer.assertIsFocused()

    imeVisible = true
    waitForIdle()
    composer.assertIsFocused()

    imeVisible = false
    waitForIdle()
    composer.assertIsNotFocused()
  }

  @Test
  fun openingChatSettingsClearsComposerFocusAndSendPreservesFocusState() = runComposeUiTest {
    var modalOpen by mutableStateOf(false)
    var sent = 0
    val page = testChatPage(
      listOf(shownMessage(Uuid.random(), byUser = false, text = "Hello there.", look = MessageLook.Complete)),
    )
    showInFocusHost(page, testComposerActions.copy(onSend = { sent++ }), modalOpen = { modalOpen })

    val composer = composerInput()
    composer.assertIsNotFocused()
    onNodeWithContentDescription(text(Res.string.composer_send)).performClick()
    assertEquals(1, sent)
    composer.assertIsNotFocused()

    composer.performClick()
    composer.assertIsFocused()

    onNodeWithContentDescription(text(Res.string.composer_send)).performClick()
    assertEquals(2, sent)
    composer.assertIsFocused()

    modalOpen = true
    waitForIdle()
    composer.assertIsNotFocused()
  }

  @Test
  fun `a tap just outside Stop's drawn edge stops the reply and keeps the composer focused`() = runComposeUiTest {
    var stopped = 0
    val reply = shownMessage(Uuid.random(), byUser = false, text = "Once upon", look = MessageLook.Writing)
    showInFocusHost(testChatPage(listOf(reply), writing = true), testComposerActions.copy(onStop = { stopped++ }))

    val composer = composerInput()
    composer.performClick()
    composer.assertIsFocused()

    onNodeWithContentDescription(text(Res.string.composer_stop))
      .performTouchInput { click(Offset(right + 2.dp.toPx(), centerY)) }
    assertEquals(1, stopped)
    composer.assertIsFocused()
  }

  @Test
  fun tappingOutsideTheComposerInAppClearsComposerFocus() = runComposeUiTest {
    val page = testChatPage(
      listOf(shownMessage(Uuid.random(), byUser = false, text = "Hello there.", look = MessageLook.Complete)),
    )
    val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = MessageWorkUi.Idle)
    val draft = TextFieldState("Draft")
    setContent {
      val navigator = rememberShellNavigator(Destination.Chats)
      GlorianaApp(
        entryProvider = { key ->
          NavEntry(key) {
            ChatContent(
              ui,
              ComposerInput(draft, emptyList(), emptyFlow()),
              PanelPlace(standingOpen = false, modalOpen = false, subpage = null),
              testChatScreenActions,
              rememberChatTimes(),
            )
          }
        },
        navigator = navigator,
        escapeKey = EscapeKey(),
        modifier = Modifier.size(400.dp, 800.dp),
      )
    }

    val composer = composerInput()
    composer.performClick()
    composer.assertIsFocused()

    onNodeWithContentDescription("Hello there.", substring = true).performClick()
    composer.assertIsNotFocused()
  }
}
