package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.characters.CharacterPageFrom
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.chat_settings_this_chat
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.opensCharacterPage
import dev.marzahn.gloriana.ui.testing.withDesktopWindow
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val FRAME_MILLIS = 16L
private const val SETTLED_MILLIS = 2_000L
private val Phone = 400.dp
private val Expanded = 1400.dp
private val Tall = 800.dp

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
class ChatPanelTest {
  private val characterId = Uuid.random()

  private fun text(resource: StringResource) = runBlocking { getString(resource) }

  private class BackInput : NavigationEventInput() {
    fun start() = dispatchOnBackStarted(NavigationEvent(swipeEdge = NavigationEvent.EDGE_RIGHT))
    fun progress(fraction: Float) =
      dispatchOnBackProgressed(NavigationEvent(swipeEdge = NavigationEvent.EDGE_RIGHT, progress = fraction))
    fun complete() = dispatchOnBackCompleted()
  }

  private class Panel {
    var open by mutableStateOf(false)
    var dismissed = 0
  }

  private val page = ChatPage(
    chat = Chat(Uuid.random(), "Ada", listOf(characterId), Uuid.random(), Uuid.random(), null),
    speaker = ChatSpeaker.Of(characterId, "Ada", avatarPath = null),
    connection = null,
    messages = emptyList(),
    choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
    writing = false,
    backgroundRefused = false,
  )

  private fun ComposeUiTest.showModalPanel(panel: Panel, back: BackInput = BackInput()) {
    val actions = ChatScreenActions(
      header = HeaderActions({}, { _, _ -> }),
      messages = MessageActions({}, {}),
      composer = ComposerActions({}, {}),
      notes = NoteActions({}, {}, {}, {}),
      panel = { PanelActions({ panel.dismissed++ }, {}, { _, _ -> }, {}, {}, {}, {}) },
      asks = AskActions({}, {}, {}, {}, {}, {}),
      onRetryLoading = {},
    )
    setContent {
      val dispatcher = LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher
      remember { dispatcher.addInput(back) }
      Box(Modifier.size(Phone, Tall)) {
        GlorianaTheme(WidthClass.of(Phone)) {
          val place = PanelPlace(standingOpen = false, modalOpen = panel.open, picking = null)
          val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null)
          ChatContent(ui, remember { TextFieldState() }, place, actions, rememberChatTimes())
        }
      }
    }
  }

  private fun ComposeUiTest.panelStart(): Dp =
    onNode(openCharacter()).getUnclippedBoundsInRoot().left

  private fun ComposeUiTest.panelExists(): Boolean =
    onAllNodes(openCharacter()).fetchSemanticsNodes().isNotEmpty()

  private fun openCharacter() = opensCharacterPage("Ada")

  @Test
  fun `the modal panel slides in from the end edge and slides back out`() = runComposeUiTest {
    val panel = Panel()
    showModalPanel(panel)
    mainClock.autoAdvance = false

    panel.open = true
    mainClock.advanceTimeBy(FRAME_MILLIS * 4)
    val sliding = panelStart()
    mainClock.advanceTimeBy(SETTLED_MILLIS)
    val settled = panelStart()
    assertTrue(sliding > settled, "the panel starts nearer the end edge ($sliding) than it rests ($settled)")

    panel.open = false
    mainClock.advanceTimeBy(FRAME_MILLIS * 4)
    assertTrue(panelExists(), "the panel is still on screen while it slides out")
    assertTrue(panelStart() > settled, "the panel moves toward the end edge as it leaves")
    mainClock.advanceTimeBy(SETTLED_MILLIS)
    assertTrue(!panelExists(), "the panel is gone once it has slid out")
  }

  @Test
  fun `a predictive Back gesture moves the modal panel toward its edge and closes it`() = runComposeUiTest {
    val panel = Panel().apply { open = true }
    val back = BackInput()
    showModalPanel(panel, back)
    waitForIdle()
    val resting = panelStart()

    back.start()
    back.progress(0.5f)
    waitForIdle()
    assertTrue(panelStart() > resting, "halfway through the gesture the panel sits toward the end edge")

    back.complete()
    waitForIdle()
    assertEquals(1, panel.dismissed)
  }

  private class Toggles {
    var standingOpen by mutableStateOf(true)
    val calls = mutableListOf<Pair<Boolean, Boolean>>()
  }

  private fun chatActions(toggles: Toggles) = ChatScreenActions(
    header = HeaderActions({}) { standing, opens ->
      toggles.calls += standing to opens
      if (standing) toggles.standingOpen = opens
    },
    messages = MessageActions({}, {}),
    composer = ComposerActions({}, {}),
    notes = NoteActions({}, {}, {}, {}),
    panel = { PanelActions({}, {}, { _, _ -> }, {}, {}, {}, {}) },
    asks = AskActions({}, {}, {}, {}, {}, {}),
    onRetryLoading = {},
  )

  private fun ComposeUiTest.showChat(width: Dp, toggles: Toggles) {
    val actions = chatActions(toggles)
    setContent {
      Box(Modifier.size(width, Tall)) {
        GlorianaTheme(WidthClass.of(width)) {
          val place = PanelPlace(standingOpen = toggles.standingOpen, modalOpen = false, picking = null)
          val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null)
          ChatContent(ui, remember { TextFieldState() }, place, actions, rememberChatTimes())
        }
      }
    }
    waitForIdle()
  }

  private fun panelToggle() = hasContentDescription(text(Res.string.chat_settings)) and
    SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

  @Test
  fun `on expanded the header's toggle is a switch, on while the panel stands open, and closes it`() =
    runComposeUiTest {
      val toggles = Toggles()
      showChat(Expanded, toggles)
      onNode(panelToggle()).assertIsOn()
      assertTrue(panelExists(), "the standing panel shows")

      onNode(panelToggle()).performClick()
      waitForIdle()

      assertEquals(listOf(true to false), toggles.calls)
      onNode(panelToggle()).assertIsOff()
      assertFalse(panelExists(), "the standing panel closed")
    }

  @Test
  fun `Escape in a desktop window leaves the standing panel open`() {
    val toggles = Toggles()
    val app: @Composable () -> Unit = {
      GlorianaTheme(WidthClass.of(Expanded)) {
        val place = PanelPlace(standingOpen = toggles.standingOpen, modalOpen = false, picking = null)
        val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null)
        ChatContent(ui, remember { TextFieldState() }, place, chatActions(toggles), rememberChatTimes())
      }
    }
    val thisChat = text(Res.string.chat_settings_this_chat)
    withDesktopWindow(DpSize(Expanded, Tall), app) {
      awaitUntil("the standing panel shows") { shows(thisChat) }

      pressKey(KeyEvent.VK_ESCAPE)
      Thread.sleep(SETTLED_MILLIS)

      assertTrue(shows(thisChat), "the standing panel is still open")
      onUiThread { assertTrue(toggles.calls.isEmpty(), "Escape toggled nothing") }
    }
  }

  @Test
  fun `on a phone the header's toggle is a switch that is off and opens the modal panel`() = runComposeUiTest {
    val toggles = Toggles()
    showChat(Phone, toggles)

    onNode(panelToggle()).assertIsOff().performClick()

    assertEquals(listOf(false to true), toggles.calls)
  }

  private class SavedUiState {
    var registry by mutableStateOf(SaveableStateRegistry(null) { true })
    var shown by mutableStateOf(true)

    fun saveAndDispose() {
      registry = SaveableStateRegistry(registry.performSave()) { true }
      shown = false
    }
  }

  private fun ComposeUiTest.pickerShowing(kind: PickerKind): Boolean =
    onAllNodes(hasText(text(Res.string.chat_settings_this_chat))).fetchSemanticsNodes().isEmpty() &&
      onAllNodes(hasText(text(kind.title))).fetchSemanticsNodes().isNotEmpty()

  @Test
  fun `the open modal panel and its picker come back when the chat page's state is restored`() = runComposeUiTest {
    LiveLibrary.use { library ->
      val chatId = runBlocking { library.startedChat() }
      val state = SavedUiState()
      lateinit var navigator: ShellNavigator
      setContent {
        if (state.shown) {
          CompositionLocalProvider(LocalSaveableStateRegistry provides state.registry) {
            library.Show {
              navigator = rememberShellNavigator(Destination.Library)
              Box(Modifier.size(Phone, Tall)) {
                GlorianaApp(koinEntryProvider(), navigator = navigator, messages = koinInject())
              }
            }
          }
        }
      }
      waitForIdle()
      runOnIdle {
        navigator.select(Destination.Chats)
        navigator.push(ChatRoute(chatId), Destination.Chats)
      }
      val settings = text(Res.string.chat_settings)
      waitForNode(settings)
      onAllNodes(hasContentDescription(settings) and hasClickAction()).onFirst().performClick()
      val preset = text(PickerKind.Preset.title)
      waitForNode(preset)
      onAllNodes(hasText(preset) and hasClickAction()).onFirst().performClick()
      waitUntil(timeoutMillis = WAIT_MILLIS) { pickerShowing(PickerKind.Preset) }

      runOnIdle(state::saveAndDispose)
      runOnIdle { state.shown = true }

      waitUntil(timeoutMillis = WAIT_MILLIS) { pickerShowing(PickerKind.Preset) }
    }
  }

  private fun ComposeUiTest.showApp(library: LiveLibrary, width: Dp): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(width, Tall)) {
          GlorianaApp(koinEntryProvider(), navigator = navigator, messages = koinInject())
        }
      }
    }
    waitForIdle()
    return navigator
  }

  private fun ComposeUiTest.waitForNode(label: String) = waitUntil(timeoutMillis = WAIT_MILLIS) {
    onAllNodes(hasText(label) or hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty()
  }

  private fun ComposeUiTest.characterPageOpensOverTheChat(width: Dp) = LiveLibrary.use { library ->
    val chatId = runBlocking { library.startedChat() }
    val navigator = showApp(library, width)
    runOnIdle {
      navigator.select(Destination.Chats)
      navigator.push(ChatRoute(chatId), Destination.Chats)
    }
    val settings = text(Res.string.chat_settings)
    waitForNode(settings)
    onAllNodes(hasContentDescription(settings) and hasClickAction()).onFirst().performClick()
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(openCharacter()).fetchSemanticsNodes().isNotEmpty() }

    onAllNodes(openCharacter()).onFirst().performClick()

    waitUntil(timeoutMillis = WAIT_MILLIS) { navigator.stack(Destination.Chats).last() is CharacterRoute }
    val pushed = assertIs<CharacterRoute>(navigator.stack(Destination.Chats).last())
    assertEquals(CharacterPageFrom.Chat, pushed.from)
    assertEquals(ChatRoute(chatId), navigator.stack(Destination.Chats).dropLast(1).last())
    val backToChat = text(Res.string.back_to_chat)
    waitForNode(backToChat)

    onAllNodes(hasContentDescription(backToChat) and hasClickAction()).onFirst().performClick()

    waitUntil(timeoutMillis = WAIT_MILLIS) { navigator.stack(Destination.Chats).last() == ChatRoute(chatId) }
    waitForIdle()
    assertFalse(panelExists(), "the panel closed first")
  }

  @Test
  fun `Character page pushes the Character over the chat with a back to Chat on a phone`() = runComposeUiTest {
    characterPageOpensOverTheChat(Phone)
  }

  @Test
  fun `Character page pushes the Character over the chat on the workbench`() = runComposeUiTest {
    characterPageOpensOverTheChat(1400.dp)
  }
}
