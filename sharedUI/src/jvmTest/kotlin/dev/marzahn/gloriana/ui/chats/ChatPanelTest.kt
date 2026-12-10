package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.lorebook.AttachResult
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.connections.ConnectionPageFrom
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.contextlog.ContextLogsRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookRoute
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.navigation.DetailMaxWidth
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.WORKBENCH_DETAIL_PANE_TAG
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.presets.PresetRoute
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.chat_lorebooks
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.chat_settings_this_chat
import dev.marzahn.gloriana.ui.resources.context_logs
import dev.marzahn.gloriana.ui.resources.edit_item
import dev.marzahn.gloriana.ui.resources.summary_title
import dev.marzahn.gloriana.ui.summary.SummaryRoute
import dev.marzahn.gloriana.ui.testing.HideCountingKeyboard
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.opensCharacterPage
import dev.marzahn.gloriana.ui.testing.withDesktopWindow
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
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
private const val SWIPE_MILLIS = 400L
private val Phone = 400.dp
private val Expanded = 1400.dp
private val NarrowWorkbench = 1000.dp
private val ShortWindow = 700.dp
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
    logs = KeptLogs.Known(emptySet()),
    impersonation = null,
    lorebooks = ChatLorebooks.None,
    summary = ChatSummaryUi.Empty,
  )

  @Composable
  private fun rememberBlankInput() = ComposerInput(remember { TextFieldState() }, emptyList(), emptyFlow())

  private fun ComposeUiTest.showModalPanel(panel: Panel, back: BackInput = BackInput()) {
    val actions = ChatScreenActions(
      header = HeaderActions({}, { _, _ -> }),
      messages = BubbleActions({}, {}, {}, {}, {}, {}, { _, _ -> }),
      composer = ComposerActions({}, {}, {}, {}, { it() }),
      notes = NoteActions({}, {}, {}, {}, {}, SummaryNoteActions({}, {}, {}, {}, {}, {})),
      panel = { testPanelActions(onClose = { panel.dismissed++ }) },
      asks = AskActions({}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
      onRetryLoading = {},
    )
    setContent {
      val dispatcher = LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher
      remember { dispatcher.addInput(back) }
      Box(Modifier.size(Phone, Tall)) {
        GlorianaTheme(WidthClass.of(Phone)) {
          val place = PanelPlace(standingOpen = false, modalOpen = panel.open, subpage = null)
          val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = MessageWorkUi.Idle)
          ChatContent(ui, rememberBlankInput(), place, actions, rememberChatTimes())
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
    assertFalse(panelExists(), "the panel is gone once it has slid out")
  }

  @Test
  fun `a Back gesture closes the modal panel`() = runComposeUiTest {
    val panel = Panel().apply { open = true }
    val back = BackInput()
    showModalPanel(panel, back)
    waitForIdle()

    val resting = onNode(openCharacter()).getUnclippedBoundsInRoot()
    back.start()
    back.progress(0.5f)
    waitForIdle()
    val following = onNode(openCharacter()).getUnclippedBoundsInRoot()

    assertEquals(0, panel.dismissed, "the panel stays open while the gesture runs")
    assertTrue(following.top > resting.top, "the sheet's content shrinks toward its middle ($resting -> $following)")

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
    messages = BubbleActions({}, {}, {}, {}, {}, {}, { _, _ -> }),
    composer = ComposerActions({}, {}, {}, {}, { it() }),
    notes = NoteActions({}, {}, {}, {}, {}, SummaryNoteActions({}, {}, {}, {}, {}, {})),
    panel = { testPanelActions() },
    asks = AskActions({}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
    onRetryLoading = {},
  )

  private fun ComposeUiTest.showChat(width: Dp, toggles: Toggles) {
    val actions = chatActions(toggles)
    setContent {
      Box(Modifier.size(width, Tall)) {
        GlorianaTheme(WidthClass.of(width)) {
          val place = PanelPlace(standingOpen = toggles.standingOpen, modalOpen = false, subpage = null)
          val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = MessageWorkUi.Idle)
          ChatContent(ui, rememberBlankInput(), place, actions, rememberChatTimes())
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

  private fun panelHeading() = isHeading() and hasContentDescription(text(Res.string.chat_settings))

  @Test
  fun `the standing panel carries the screen-reader heading Chat settings`() = runComposeUiTest {
    showChat(Expanded, Toggles())
    onNode(panelHeading()).assertExists()
  }

  @Test
  fun `the open modal panel carries the screen-reader heading Chat settings`() = runComposeUiTest {
    showModalPanel(Panel().apply { open = true })
    waitForIdle()
    onNode(panelHeading()).assertExists()
  }

  @Test
  fun `Escape in a desktop window leaves the standing panel open`() {
    val toggles = Toggles()
    val app: @Composable () -> Unit = {
      GlorianaTheme(WidthClass.of(Expanded)) {
        val place = PanelPlace(standingOpen = toggles.standingOpen, modalOpen = false, subpage = null)
        val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = MessageWorkUi.Idle)
        ChatContent(ui, rememberBlankInput(), place, chatActions(toggles), rememberChatTimes())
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
  fun `opening the standing panel leaves the composer focused and doesn't hide the keyboard`() = runComposeUiTest {
    val toggles = Toggles().apply { standingOpen = false }
    val keyboard = HideCountingKeyboard()
    val actions = chatActions(toggles)
    setContent {
      CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
        Box(Modifier.size(Expanded, Tall)) {
          GlorianaTheme(WidthClass.of(Expanded)) {
            val place = PanelPlace(standingOpen = toggles.standingOpen, modalOpen = false, subpage = null)
            val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = MessageWorkUi.Idle)
            ChatContent(ui, rememberBlankInput(), place, actions, rememberChatTimes())
          }
        }
      }
    }
    onNode(hasSetTextAction()).performClick().assertIsFocused()

    toggles.standingOpen = true
    waitForIdle()

    assertTrue(panelExists(), "the standing panel shows")
    onNode(hasSetTextAction()).assertIsFocused()
    assertEquals(0, keyboard.hides)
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
                GlorianaApp(koinEntryProvider(), navigator, EscapeKey(), messages = koinInject())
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

  @Test
  fun `a swipe from the end edge over the chat opens the modal panel, which stays open across a restore`() =
    runComposeUiTest {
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
                  GlorianaApp(koinEntryProvider(), navigator, EscapeKey(), messages = koinInject())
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
        waitForNode(text(Res.string.chat_settings))
        val thisChat = text(Res.string.chat_settings_this_chat)
        assertFalse(shows(thisChat), "the panel starts closed")

        onRoot().performTouchInput {
          swipe(Offset(width * 0.95f, height / 2f), Offset(width * 0.15f, height / 2f), SWIPE_MILLIS)
        }
        waitUntil(timeoutMillis = WAIT_MILLIS) { shows(thisChat) }

        runOnIdle(state::saveAndDispose)
        runOnIdle { state.shown = true }

        waitUntil(timeoutMillis = WAIT_MILLIS) { shows(thisChat) }
      }
    }

  @Test
  fun `on the workbench with a narrow chat pane the modal sheet runs the pane's full height under the top bar`() =
    runComposeUiTest {
      LiveLibrary.use { library ->
        val chatId = runBlocking { library.startedChat() }
        val navigator = showApp(library, NarrowWorkbench, height = ShortWindow)
        runOnIdle {
          navigator.select(Destination.Chats)
          navigator.push(ChatRoute(chatId), Destination.Chats)
        }
        val settings = text(Res.string.chat_settings)
        waitForNode(settings)
        onAllNodes(hasContentDescription(settings) and hasClickAction()).onFirst().performClick()
        waitUntil(timeoutMillis = WAIT_MILLIS) { shows(text(Res.string.chat_settings_this_chat)) }

        val sheet = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).getUnclippedBoundsInRoot()
        assertEquals(ShortWindow, sheet.bottom, "the sheet reaches the window's bottom edge")
        assertEquals(NarrowWorkbench, sheet.right, "the sheet sits on the window's end edge")
        val detailPane = onNodeWithTag(WORKBENCH_DETAIL_PANE_TAG).getUnclippedBoundsInRoot()
        assertEquals(detailPane.top, sheet.top, "the sheet starts where the top bar ends")
      }
    }

  private fun ComposeUiTest.shows(label: String): Boolean =
    onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()

  private class TestWindow(width: Dp, val height: Dp = Tall, endCutout: Dp = 0.dp) {
    var width by mutableStateOf(width)
    var endCutout by mutableStateOf(endCutout)
  }

  private fun ComposeUiTest.showApp(library: LiveLibrary, width: Dp, height: Dp = Tall): ShellNavigator =
    showApp(library, TestWindow(width, height))

  private fun ComposeUiTest.showApp(library: LiveLibrary, window: TestWindow): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(window.width, window.height)) {
          val safeArea = WindowInsets(right = window.endCutout)
          GlorianaApp(koinEntryProvider(), navigator, EscapeKey(), messages = koinInject(), safeArea = safeArea)
        }
      }
    }
    waitForIdle()
    return navigator
  }

  @Test
  fun `on the workbench an end cutout keeps the standing panel where a window narrower by the cutout puts it`() =
    runSkikoComposeUiTest(Size(Expanded.value, Tall.value), Density(1f)) {
      LiveLibrary.use { library ->
        val chatId = runBlocking { library.startedChat() }
        val endCutout = 60.dp
        val window = TestWindow(Expanded, endCutout = endCutout)
        val navigator = showApp(library, window)
        val detailPane = onNodeWithTag(WORKBENCH_DETAIL_PANE_TAG).getUnclippedBoundsInRoot()
        val detailPaneWidth = detailPane.right - detailPane.left
        assertTrue(detailPaneWidth > DetailMaxWidth + endCutout, "the detail pane is wide enough to centre its column")
        openChatSettings(navigator, chatId)
        waitUntil(timeoutMillis = WAIT_MILLIS) { panelExists() }
        waitForIdle()
        val besideCutout = onAllNodes(openCharacter()).onFirst().getUnclippedBoundsInRoot().right

        window.width = Expanded - endCutout
        window.endCutout = 0.dp
        waitForIdle()
        val narrower = onAllNodes(openCharacter()).onFirst().getUnclippedBoundsInRoot().right

        val onceOutsideTheColumn = "the cutout's inset applies once, outside the centred detail column"
        assertEquals(narrower.value, besideCutout.value, absoluteTolerance = 0.5f, onceOutsideTheColumn)
      }
    }

  private fun ComposeUiTest.waitForNode(label: String) = waitUntil(timeoutMillis = WAIT_MILLIS) {
    onAllNodes(hasText(label) or hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty()
  }

  private fun ComposeUiTest.openChatSettings(navigator: ShellNavigator, chatId: Uuid) {
    runOnIdle {
      navigator.select(Destination.Chats)
      navigator.push(ChatRoute(chatId), Destination.Chats)
    }
    val settings = text(Res.string.chat_settings)
    waitForNode(settings)
    onAllNodes(hasContentDescription(settings) and hasClickAction()).onFirst().performClick()
  }

  private fun ComposeUiTest.characterPageOpensOverTheChat(width: Dp) = LiveLibrary.use { library ->
    val chatId = runBlocking { library.startedChat() }
    val navigator = showApp(library, width)
    openChatSettings(navigator, chatId)
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(openCharacter()).fetchSemanticsNodes().isNotEmpty() }

    onAllNodes(openCharacter()).onFirst().performClick()

    waitUntil(timeoutMillis = WAIT_MILLIS) { navigator.stack(Destination.Chats).last() is CharacterRoute }
    val pushed = assertIs<CharacterRoute>(navigator.stack(Destination.Chats).last())
    assertEquals(LibraryPageFrom.Chat, pushed.from)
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
    characterPageOpensOverTheChat(Expanded)
  }

  private sealed interface BackMethod {
    fun trigger(test: ComposeUiTest)

    data object Button : BackMethod {
      override fun trigger(test: ComposeUiTest) {
        val backToChat = runBlocking { getString(Res.string.back_to_chat) }
        test.onAllNodes(hasContentDescription(backToChat) and hasClickAction()).onFirst().performClick()
      }
    }

    class System(private val input: BackInput) : BackMethod {
      override fun trigger(test: ComposeUiTest) {
        test.runOnIdle {
          input.start()
          input.complete()
        }
      }
    }
  }

  private fun ComposeUiTest.showAppWithBack(library: LiveLibrary, width: Dp, back: BackInput): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      val dispatcher = LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher
      remember { dispatcher.addInput(back) }
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(width, Tall)) {
          GlorianaApp(koinEntryProvider(), navigator, EscapeKey(), messages = koinInject())
        }
      }
    }
    waitForIdle()
    return navigator
  }

  private fun ComposeUiTest.followAndReturn(
    navigator: ShellNavigator,
    chatId: Uuid,
    target: SemanticsMatcher,
    expectedRoute: NavKey,
    back: BackMethod,
  ) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(target).fetchSemanticsNodes().isNotEmpty() }
    onAllNodes(target).onFirst().performScrollTo().performClick()
    waitUntil(timeoutMillis = WAIT_MILLIS) { navigator.stack(Destination.Chats).last() == expectedRoute }
    waitForNode(text(Res.string.back_to_chat))
    back.trigger(this)
    waitUntil(timeoutMillis = WAIT_MILLIS) { navigator.stack(Destination.Chats).last() == ChatRoute(chatId) }
    waitForIdle()
  }

  private fun ComposeUiTest.followPencilAndReturn(
    navigator: ShellNavigator,
    chatId: Uuid,
    itemName: String,
    expectedRoute: NavKey,
    back: BackMethod,
  ) {
    val label = runBlocking { getString(Res.string.edit_item, itemName) }
    followAndReturn(navigator, chatId, hasContentDescription(label) and hasClickAction(), expectedRoute, back)
  }

  private fun ComposeUiTest.assertMainPanelOpen() {
    assertTrue(panelExists(), "the panel stays open after Back")
    assertTrue(shows(text(Res.string.chat_settings_this_chat)), "the panel stays on its main page")
  }

  private fun ComposeUiTest.assertLorebooksSubpageOpen(lorebookName: String) {
    val editLorebook = runBlocking { getString(Res.string.edit_item, lorebookName) }
    assertTrue(shows(text(Res.string.chat_lorebooks)), "the Lorebooks subpage stays open after Back")
    assertTrue(
      onAllNodes(hasContentDescription(editLorebook) and hasClickAction()).fetchSemanticsNodes().isNotEmpty(),
      "the lorebook pencil is shown on the Lorebooks subpage",
    )
    assertFalse(shows(text(Res.string.chat_settings_this_chat)), "the panel stays on the Lorebooks subpage")
  }

  private fun ComposeUiTest.pencilsKeepPanelOpen(width: Dp) = LiveLibrary.use { library ->
    val connection = library.created("Home box")
    val lorebookId = Uuid.random()
    val (chatId, personaId, presetId) = runBlocking {
      val lorebooks = library.koin.get<LorebookRepository>()
      assertEquals(
        LorebookSaveResult.Saved(lorebookId),
        lorebooks.create(Lorebook(lorebookId, "Tavern", global = false, entries = emptyList())),
      )
      val chats = library.koin.get<ChatRepository>()
      val defaults = chats.newChatDefaults()
      val pId = checkNotNull(defaults.personaId)
      val prId = checkNotNull(defaults.presetId)
      val started = assertIs<StartChatResult.Started>(
        chats.start(NewChat(library.importedCharacter("Ada"), pId, prId, connection.id)),
      )
      assertEquals(AttachResult.Attached, lorebooks.attach(lorebookId, AttachTarget.Chat(started.chatId)))
      Triple(started.chatId, pId, prId)
    }
    val backInput = BackInput()
    val backMethods = listOf(BackMethod.Button, BackMethod.System(backInput))
    val navigator = showAppWithBack(library, width, backInput)
    openChatSettings(navigator, chatId)

    val mainPencils = listOf(
      "User" to PersonaRoute.Saved(personaId, LibraryPageFrom.Chat),
      "Default" to PresetRoute(presetId, LibraryPageFrom.Chat),
      "Home box" to ConnectionRoute.Saved(connection.id, ConnectionPageFrom.Chat),
    )
    mainPencils.forEach { (name, route) ->
      backMethods.forEach { back ->
        followPencilAndReturn(navigator, chatId, name, route, back)
        assertMainPanelOpen()
      }
    }

    val lorebooksRow = text(Res.string.chat_lorebooks)
    waitForNode(lorebooksRow)
    onAllNodes(hasText(lorebooksRow) and hasClickAction()).onFirst().performClick()
    backMethods.forEach { back ->
      followPencilAndReturn(navigator, chatId, "Tavern", LorebookRoute(lorebookId, LibraryPageFrom.Chat), back)
      assertLorebooksSubpageOpen("Tavern")
    }
  }

  @Test
  fun `pencils in chat settings keep the modal panel open on the same page after back`() = runComposeUiTest {
    pencilsKeepPanelOpen(Phone)
  }

  @Test
  fun `pencils in chat settings keep the standing panel open on the same page after back`() = runComposeUiTest {
    pencilsKeepPanelOpen(Expanded)
  }

  private fun ComposeUiTest.summaryAndContextLogsKeepPanelOpen(width: Dp) = LiveLibrary.use { library ->
    val chatId = runBlocking { library.startedChat() }
    val backInput = BackInput()
    val backMethods = listOf(BackMethod.Button, BackMethod.System(backInput))
    val navigator = showAppWithBack(library, width, backInput)
    openChatSettings(navigator, chatId)

    val rows = listOf(
      text(Res.string.summary_title) to SummaryRoute(chatId),
      text(Res.string.context_logs) to ContextLogsRoute(chatId),
    )
    rows.forEach { (label, route) ->
      backMethods.forEach { back ->
        followAndReturn(navigator, chatId, hasText(label) and hasClickAction(), route, back)
        assertMainPanelOpen()
      }
    }
  }

  @Test
  fun `Summary and Context logs in chat settings keep the modal panel open on the same page after back`() =
    runComposeUiTest {
      summaryAndContextLogsKeepPanelOpen(Phone)
    }

  @Test
  fun `Summary and Context logs in chat settings keep the standing panel open on the same page after back`() =
    runComposeUiTest {
      summaryAndContextLogsKeepPanelOpen(Expanded)
    }
}
