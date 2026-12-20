package dev.marzahn.gloriana.ui.components

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.tasks.ProcessHold
import dev.marzahn.gloriana.ui.chats.BubbleActions
import dev.marzahn.gloriana.ui.chats.BubbleContext
import dev.marzahn.gloriana.ui.chats.ChatComposer
import dev.marzahn.gloriana.ui.chats.ChatPage
import dev.marzahn.gloriana.ui.chats.ChatSpeaker
import dev.marzahn.gloriana.ui.chats.ChatSummaryUi
import dev.marzahn.gloriana.ui.chats.ChoiceLists
import dev.marzahn.gloriana.ui.chats.ComposerActions
import dev.marzahn.gloriana.ui.chats.ComposerButton
import dev.marzahn.gloriana.ui.chats.ComposerInput
import dev.marzahn.gloriana.ui.chats.Impersonate
import dev.marzahn.gloriana.ui.chats.ImpersonateState
import dev.marzahn.gloriana.ui.chats.ImproveWritingState
import dev.marzahn.gloriana.ui.chats.KeptLogs
import dev.marzahn.gloriana.ui.chats.MessageLook
import dev.marzahn.gloriana.ui.chats.MessageRow
import dev.marzahn.gloriana.ui.chats.MessageWorkUi
import dev.marzahn.gloriana.ui.chats.ShownMessage
import dev.marzahn.gloriana.ui.chats.ShownSwipe
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import kotlin.uuid.Uuid

private const val DIALOG_FIELD = "dialog-field"

class FocusParkDeviceTest {
  private val compose = createAndroidComposeRule<ComponentActivity>()

  @get:Rule
  val rules: RuleChain = edgeToEdgeKeyboardRules(compose)

  @Test
  fun searchFieldEscapeInNonTouchModeLeavesNoFieldFocused() {
    var query by mutableStateOf("")
    var hostView: View? = null
    var imeVisible by mutableStateOf(false)
    val focusRequester = FocusRequester()
    compose.setContent {
      hostView = LocalView.current
      GlorianaTheme(WidthClass.of(400.dp)) {
        WindowFocusHost(onImeVisibleChange = { imeVisible = it }) { hostModifier ->
          Column(hostModifier.fillMaxSize()) {
            SearchField(
              query = query,
              onQueryChange = { query = it },
              placeholder = "Search",
              modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
          }
        }
      }
    }
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { compose.activity.hasWindowFocus() }
    compose.runOnUiThread {
      focusRequester.requestFocus()
    }
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { imeVisible }
    val search = compose.onNodeWithTag(SEARCH_FIELD_TEST_TAG)
    search.assertIsFocused()

    enterNonTouchMode(hostView, search)

    sendKey(KeyEvent.KEYCODE_ESCAPE)
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { !imeVisible }
    compose.waitForIdle()

    search.assertIsNotFocused()
    assertTrue(
      "Escape on empty SearchField in non-touch mode must leave no field focused",
      compose.onAllNodes(isFocused()).fetchSemanticsNodes().isEmpty(),
    )
  }

  @Test
  fun chatComposerEscapeInNonTouchModeLeavesNoFieldFocused() {
    var hostView: View? = null
    var imeVisible by mutableStateOf(false)
    var park: FocusPark? = null
    val draft = TextFieldState()
    compose.setContent {
      hostView = LocalView.current
      GlorianaTheme(WidthClass.of(400.dp)) {
        WindowFocusHost(onImeVisibleChange = { imeVisible = it }) { hostModifier ->
          park = LocalFocusPresses.current?.park
          Column(hostModifier.fillMaxSize()) {
            ChatComposer(
              input = ComposerInput(draft = draft, shortcuts = emptyList(), focusAsks = emptyFlow()),
              button = ComposerButton.Send,
              impersonate = Impersonate(persona = "You", state = ImpersonateState.Ready),
              improveWriting = ImproveWritingState.Ready,
              actions = ComposerActions(
                onSend = {},
                onStop = {},
                onAddShortcuts = {},
                onImpersonate = {},
                beforeInsert = { it() },
                onImproveWriting = {},
              ),
              sendOnEnter = false,
            )
          }
        }
      }
    }
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { compose.activity.hasWindowFocus() }
    val composer = compose.onNode(hasSetTextAction())
    composer.performClick()
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { imeVisible }
    composer.assertIsFocused()

    enterNonTouchMode(hostView, composer)

    sendKey(KeyEvent.KEYCODE_ESCAPE)
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { !imeVisible }
    compose.waitForIdle()

    assertFalse("Escape on ChatComposer must close the keyboard", imeVisible)
    assertTrue("Escape on ChatComposer in non-touch mode must park focus", requireNotNull(park).canFocus)
    composer.assertIsNotFocused()
    assertTrue(
      "Escape on ChatComposer in non-touch mode must leave no field focused",
      compose.onAllNodes(isFocused()).fetchSemanticsNodes().isEmpty(),
    )
  }

  @Test
  fun openingMessageRowMenuInNonTouchModeParksFocusAndClosesKeyboard() {
    var hostView: View? = null
    var imeVisible by mutableStateOf(false)
    var park: FocusPark? = null
    val message = testShownMessage()
    val context = testBubbleContext(message)
    compose.setContent {
      hostView = LocalView.current
      GlorianaTheme(WidthClass.of(400.dp)) {
        WindowFocusHost(onImeVisibleChange = { imeVisible = it }) { hostModifier ->
          park = LocalFocusPresses.current?.park
          var draft by remember { mutableStateOf("") }
          Column(hostModifier.fillMaxSize()) {
            GlorianaTextField(
              value = draft,
              onValueChange = { draft = it },
              modifier = Modifier.fillMaxWidth().testTag(DIALOG_FIELD),
            )
            MessageRow(message = message, context = context)
          }
        }
      }
    }
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { compose.activity.hasWindowFocus() }
    val field = compose.onNodeWithTag(DIALOG_FIELD)
    field.performClick()
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { imeVisible }
    field.assertIsFocused()

    enterNonTouchMode(hostView, field)

    compose
      .onNode(hasContentDescription(message.text, substring = true))
      .performSemanticsAction(SemanticsActions.OnLongClick)
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { !imeVisible }
    compose.waitForIdle()

    assertFalse("Opening MessageRow menu must close the keyboard", imeVisible)
    assertTrue("Opening MessageRow menu in non-touch mode must park focus", requireNotNull(park).canFocus)
    field.assertIsNotFocused()
  }

  @Test
  fun clearingFocusInNonTouchModeLeavesHostParentViewUnmodified() {
    var hostView: View? = null
    var clearFocus: (() -> Unit)? = null
    compose.setContent {
      hostView = LocalView.current
      GlorianaTheme(WidthClass.of(400.dp)) {
        WindowFocusHost { hostModifier ->
          clearFocus = rememberClearFocus()
          var text by remember { mutableStateOf("") }
          Column(hostModifier.fillMaxSize()) {
            GlorianaTextField(
              value = text,
              onValueChange = { text = it },
              modifier = Modifier.fillMaxWidth().testTag(DIALOG_FIELD),
            )
          }
        }
      }
    }
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { compose.activity.hasWindowFocus() }
    val field = compose.onNodeWithTag(DIALOG_FIELD)
    field.performClick()
    field.assertIsFocused()

    val parent = requireNotNull(hostView?.parent as? ViewGroup)
    val sentinelListener = View.OnFocusChangeListener { _, _ -> }
    var priorFocusable = false
    var priorDescendantFocusability = 0
    var priorHighlight = false
    compose.runOnUiThread {
      parent.onFocusChangeListener = sentinelListener
      priorFocusable = parent.isFocusable
      priorDescendantFocusability = parent.descendantFocusability
      priorHighlight = parent.defaultFocusHighlightEnabled
    }

    enterNonTouchMode(hostView, field)
    compose.runOnUiThread {
      requireNotNull(clearFocus).invoke()
    }
    compose.waitForIdle()

    field.assertIsNotFocused()
    compose.runOnUiThread {
      assertEquals(priorFocusable, parent.isFocusable)
      assertEquals(priorDescendantFocusability, parent.descendantFocusability)
      assertEquals(priorHighlight, parent.defaultFocusHighlightEnabled)
      assertSame(sentinelListener, parent.onFocusChangeListener)
    }
  }

  @Test
  fun escapeAndComposeShortcutStillArriveRightAfterBackClosesKeyboardInNonTouchMode() {
    var hostView: View? = null
    var imeVisible by mutableStateOf(false)
    var shortcutReceived by mutableStateOf(false)
    var dismissed by mutableStateOf(false)
    compose.setContent {
      hostView = LocalView.current
      GlorianaTheme(WidthClass.of(400.dp)) {
        DialogFocusHost(
          onDismiss = { dismissed = true },
          onImeVisibleChange = { imeVisible = it },
        ) { hostModifier ->
          var text by remember { mutableStateOf("") }
          Column(
            Modifier
              .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.K) {
                  shortcutReceived = true
                  true
                } else {
                  false
                }
              }
              .then(hostModifier)
              .fillMaxSize(),
          ) {
            GlorianaTextField(
              value = text,
              onValueChange = { text = it },
              modifier = Modifier.fillMaxWidth().testTag(DIALOG_FIELD),
            )
          }
        }
      }
    }
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { compose.activity.hasWindowFocus() }
    val field = compose.onNodeWithTag(DIALOG_FIELD)
    field.performClick()
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { imeVisible }
    field.assertIsFocused()

    enterNonTouchMode(hostView, field)
    sendKey(KeyEvent.KEYCODE_BACK)
    compose.waitUntil(DEVICE_TIMEOUT_MILLIS) { !imeVisible }
    compose.waitForIdle()

    assertFalse("Back must close the keyboard", imeVisible)
    field.assertIsNotFocused()

    sendKey(KeyEvent.KEYCODE_K)
    compose.waitForIdle()
    assertTrue("Compose onKeyEvent shortcut must arrive while focus is parked", shortcutReceived)

    sendKey(KeyEvent.KEYCODE_ESCAPE)
    compose.waitForIdle()
    assertTrue("DialogFocusHost dismissOnEscape must fire while focus is parked", dismissed)
  }

  private fun enterNonTouchMode(hostView: View?, focusedField: SemanticsNodeInteraction) {
    InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    compose.waitForIdle()
    if (compose.runOnUiThread { requireNotNull(hostView).isInTouchMode }) {
      sendKey(KeyEvent.KEYCODE_DPAD_LEFT)
      compose.waitForIdle()
    }
    compose.runOnUiThread {
      assertFalse("Must be in non-touch mode", requireNotNull(hostView).isInTouchMode)
    }
    focusedField.assertIsFocused()
  }

  private fun sendKey(keyCode: Int) = InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(keyCode)

  private fun testShownMessage(): ShownMessage = ShownMessage(
    id = Uuid.random(),
    byUser = false,
    text = "Hello from Ada",
    look = MessageLook.Complete,
    hidden = false,
    swipe = ShownSwipe(index = 0, count = 1),
    swipeControl = null,
    sideFailure = null,
    position = 0L,
    reasoning = "",
  )

  private fun testBubbleContext(message: ShownMessage): BubbleContext {
    val characterId = Uuid.random()
    val page = ChatPage(
      chat = Chat(
        id = Uuid.random(),
        title = "Ada",
        characterIds = listOf(characterId),
        personaId = Uuid.random(),
        presetId = Uuid.random(),
        connectionId = null,
      ),
      speaker = ChatSpeaker.Of(characterId, "Ada", avatarPath = null),
      connection = null,
      messages = listOf(message),
      choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
      writing = false,
      processHold = ProcessHold.Released,
      logs = KeptLogs.Known(emptySet()),
      impersonation = null,
      lorebooks = ChatLorebooks.None,
      summary = ChatSummaryUi.Empty,
    )
    return BubbleContext(
      speakerName = "Ada",
      page = page,
      work = MessageWorkUi.Idle,
      maxWidth = 320.dp,
      latestCharacterMessageId = message.id,
      actions = BubbleActions(
        onRetry = {},
        onOpenConnection = {},
        on = {},
        onOpenLog = {},
        onOpenSummary = {},
        onRunChatScripts = {},
        onSetBlockOpen = { _, _ -> },
      ),
      copy = {},
    )
  }
}
