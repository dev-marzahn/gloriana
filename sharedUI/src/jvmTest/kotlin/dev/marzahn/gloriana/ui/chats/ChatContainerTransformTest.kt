package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LocalSafeArea
import dev.marzahn.gloriana.ui.navigation.Shell
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.setup.SetupGate
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

private val ViewportWidth = 412.dp
private val ViewportHeight = 760.dp
private const val SETTLE_MILLIS = 700L
private const val LOAD_DELAY_MILLIS = 160L
private const val FRAME_MILLIS = 16L
private const val LOADING_FRAME_COUNT = (LOAD_DELAY_MILLIS / FRAME_MILLIS).toInt() - 2
private const val TRANSITION_FRAME_COUNT = 15
private const val COMPOSER_BOTTOM_TOLERANCE = 40f
private const val MID_CONTAINER_MIN_SHARE = 0.2f
private const val MID_CONTAINER_MAX_SHARE = 0.85f
private const val COMPOSER_BOTTOM_MIN_SHARE = 0.7f

@OptIn(ExperimentalTestApi::class)
class ChatContainerTransformTest {
  @Test
  fun chatRouteEqualityIgnoresOpeningHeader() {
    val row = sampleRow(Uuid.random())
    val plain = ChatRoute(row.id)
    val seeded = ChatRoute(row)

    assertEquals(plain, seeded)
    assertEquals(plain.hashCode(), seeded.hashCode())
    assertEquals(plain.toString(), seeded.toString())
  }

  @Test
  fun stalePreviewIsNotShownWhenChatIsReopenedViaOpenChat() = runComposeUiTest {
    val chatA = Uuid.random()
    val chatB = Uuid.random()
    val staleRow = sampleRow(chatA).copy(title = "Stale Wren")
    val navigator = showLoadingChatShell()

    runOnIdle { navigator.openChat(chatA) }
    runOnIdle { navigator.pickChat(staleRow) }
    runOnIdle { navigator.openChat(chatB) }
    runOnIdle { navigator.showChats() }
    runOnIdle { navigator.openChat(chatA) }

    assertFalse(
      onAllNodesWithText("Stale Wren").fetchSemanticsNodes().isNotEmpty(),
      "Stale preview from an unconsumed pickChat(row) must not appear when reopening via openChat",
    )
  }

  @Test
  fun pushFromChatRowGrowsContainerWithSharedHeaderAndKeepsComposerAtBottomWhileLoading() = runComposeUiTest {
    val navigator = showChatShell(loadDelayMs = LOAD_DELAY_MILLIS)
    mainClock.autoAdvance = false
    val row = measureRowBounds()
    val settled = measureSettledBounds(navigator)

    onNodeWithText("Wren").performClick()
    assertTransitionFrames(row, settled, direction = "Push", headerFrameLimit = LOADING_FRAME_COUNT)

    mainClock.advanceTimeBy(SETTLE_MILLIS)
    assertEquals(2, navigator.stack(Destination.Chats).size)
  }

  @Test
  fun backFromChatShrinksContainerAndKeepsComposerAtBottom() = runComposeUiTest {
    val navigator = showChatShell(loadDelayMs = 0L)
    mainClock.autoAdvance = false
    val row = measureRowBounds()
    onNodeWithText("Wren").performClick()
    mainClock.advanceTimeBy(SETTLE_MILLIS)
    val settled = SettledBounds(
      headerTop = onAllNodesWithText("Wren").onFirst().getBoundsInRoot().top.value,
      composerTop = onNodeWithText("Write a message", substring = true).getBoundsInRoot().top.value,
    )

    runOnIdle { navigator.pop(Destination.Chats) }
    assertTransitionFrames(row, settled, direction = "Back", headerFrameLimit = TRANSITION_FRAME_COUNT)

    mainClock.advanceTimeBy(SETTLE_MILLIS)
    assertEquals(1, navigator.stack(Destination.Chats).size)
  }

  private data class RowBounds(val top: Float, val bottom: Float) {
    val height: Float get() = bottom - top
  }

  private data class SettledBounds(val headerTop: Float, val composerTop: Float)

  private fun ComposeUiTest.measureRowBounds(): RowBounds {
    val bounds = onNodeWithText("Wren").getBoundsInRoot()
    return RowBounds(bounds.top.value, bounds.bottom.value)
  }

  private fun ComposeUiTest.measureSettledBounds(navigator: ShellNavigator): SettledBounds {
    onNodeWithText("Wren").performClick()
    mainClock.advanceTimeBy(SETTLE_MILLIS)
    val headerTop = onAllNodesWithText("Wren").onFirst().getBoundsInRoot().top.value
    val composerTop = onNodeWithText("Write a message", substring = true).getBoundsInRoot().top.value
    assertTrue(
      composerTop > ViewportHeight.value * COMPOSER_BOTTOM_MIN_SHARE,
      "Settled composer should sit near the bottom of the screen, was $composerTop",
    )
    runOnIdle { navigator.pop(Destination.Chats) }
    mainClock.advanceTimeBy(SETTLE_MILLIS)
    return SettledBounds(headerTop, composerTop)
  }

  private fun ComposeUiTest.assertTransitionFrames(
    row: RowBounds,
    settled: SettledBounds,
    direction: String,
    headerFrameLimit: Int,
  ) {
    val growthSpan = ViewportHeight.value - row.height
    val minMidHeight = row.height + growthSpan * MID_CONTAINER_MIN_SHARE
    val maxMidHeight = row.height + growthSpan * MID_CONTAINER_MAX_SHARE
    var midContainerObserved = false
    var travellingHeaderObserved = false
    for (frame in 1..TRANSITION_FRAME_COUNT) {
      mainClock.advanceTimeByFrame()
      val wrens = onAllNodesWithText("Wren").fetchSemanticsNodes()
      val containerHeight = wrens.firstOrNull()?.boundsInRoot?.height
      if (containerHeight != null && containerHeight in minMidHeight..maxMidHeight) {
        midContainerObserved = true
      }
      if (frame <= headerFrameLimit && wrens.size >= 2) {
        val headerTop = wrens[1].boundsInRoot.top
        if (headerTop > settled.headerTop && headerTop < row.bottom) {
          travellingHeaderObserved = true
        }
      }
      assertComposerAtBottom(settled.composerTop, direction, frame)
    }
    assertTrue(midContainerObserved, "$direction: chat container should animate smoothly between row and page bounds")
    assertTrue(
      travellingHeaderObserved,
      "$direction: chat header title should travel between row and header within the first $headerFrameLimit frames",
    )
  }

  private fun ComposeUiTest.assertComposerAtBottom(settledComposerTop: Float, direction: String, frame: Int) {
    val floor = settledComposerTop - COMPOSER_BOTTOM_TOLERANCE
    for (composer in onAllNodesWithText("Write a message", substring = true).fetchSemanticsNodes()) {
      if (composer.boundsInRoot.height > 0f) {
        assertTrue(
          composer.boundsInRoot.top >= floor,
          "$direction frame $frame: composer moved to y=${composer.boundsInRoot.top} (expected >= $floor)",
        )
      }
    }
  }

  private fun ComposeUiTest.showLoadingChatShell(): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(Destination.Chats)
      val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>())
      val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
      val times = rememberChatTimes()
      val entries = Destination.entries.associateWith { dest ->
        rememberDecoratedNavEntries(navigator.stack(dest), decorators) { key ->
          NavEntry(key, contentKey = key.toString()) {
            when (key) {
              is ChatRoute -> ChatContent(
                ChatUi(ChatPageState.Loading(key.openingHeader), note = null, ask = null, work = MessageWorkUi.Idle),
                ComposerInput(remember { TextFieldState() }, emptyList(), emptyFlow()),
                closed,
                chatActions(navigator),
                times,
              )
              else -> Box(Modifier.size(ViewportWidth, ViewportHeight))
            }
          }
        }
      }
      ThemedChatShell(navigator, entries)
    }
    return navigator
  }

  private fun ComposeUiTest.showChatShell(loadDelayMs: Long): ShellNavigator {
    val chatId = Uuid.random()
    val page = samplePage(chatId)
    val row = sampleRow(chatId)
    lateinit var navigator: ShellNavigator
    setContent {
      navigator = rememberShellNavigator(Destination.Chats)
      val entries = chatEntries(navigator, row, page, loadDelayMs)
      ThemedChatShell(navigator, entries)
    }
    return navigator
  }

  @Composable
  private fun ThemedChatShell(navigator: ShellNavigator, entries: Map<Destination, List<NavEntry<NavKey>>>) {
    GlorianaTheme(WidthClass.Compact, reducedMotion = false) {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(top = 50.dp, bottom = 24.dp)) {
        Box(Modifier.size(ViewportWidth, ViewportHeight)) {
          Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
        }
      }
    }
  }

  private fun samplePage(chatId: Uuid): ChatPage {
    val characterId = Uuid.random()
    return ChatPage(
      chat = Chat(chatId, "Wren", listOf(characterId), Uuid.random(), Uuid.random(), null),
      speaker = ChatSpeaker.Of(characterId, "Wren", avatarPath = null),
      connection = null,
      messages = listOf(shownMessage(Uuid.random(), byUser = false, "Hello there.", MessageLook.Complete)),
      choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
      writing = false,
      backgroundRefused = false,
      logs = KeptLogs.Known(emptySet()),
      impersonation = null,
      lorebooks = ChatLorebooks.None,
      summary = ChatSummaryUi.Empty,
    )
  }

  private fun sampleRow(chatId: Uuid) = ChatRow(
    id = chatId,
    title = "Wren",
    picture = ChatRowPicture.Of(Uuid.random(), "Wren", avatarPath = null),
    excerpt = ChatRowExcerpt.Said(byUser = false, parts = listOf(ExcerptPart.Words("Hello there."))),
    status = null,
    activeAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
  )

  private fun chatActions(navigator: ShellNavigator) = ChatScreenActions(
    header = HeaderActions({ navigator.pop(Destination.Chats) }, { _, _ -> }),
    messages = BubbleActions({}, {}, {}, {}, {}, {}, { _, _ -> }),
    composer = ComposerActions({}, {}, {}, {}, { it() }),
    notes = NoteActions({}, {}, {}, {}, {}, SummaryNoteActions({}, {}, {}, {}, {}, {})),
    panel = { PanelActions({}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}) },
    asks = AskActions({}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
    onRetryLoading = {},
  )

  @Composable
  private fun chatEntries(
    navigator: ShellNavigator,
    row: ChatRow,
    page: ChatPage,
    loadDelayMs: Long,
  ): Map<Destination, List<NavEntry<NavKey>>> {
    val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>())
    val times = rememberChatTimes()
    val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    val actions = chatActions(navigator)
    return Destination.entries.associateWith { dest ->
      rememberDecoratedNavEntries(navigator.stack(dest), decorators) { key ->
        NavEntry(key, contentKey = key.toString()) {
          when (key) {
            is ChatRoute -> {
              var state by remember {
                val initial = if (loadDelayMs == 0L) {
                  ChatPageState.Shown(page)
                } else {
                  ChatPageState.Loading(key.openingHeader)
                }
                mutableStateOf<ChatPageState>(initial)
              }
              if (loadDelayMs > 0L) {
                LaunchedEffect(key) {
                  delay(loadDelayMs)
                  state = ChatPageState.Shown(page)
                }
              }
              ChatContent(
                ChatUi(state, note = null, ask = null, work = MessageWorkUi.Idle),
                ComposerInput(remember { TextFieldState() }, emptyList(), emptyFlow()),
                closed,
                actions,
                times,
              )
            }
            else -> ChatsContent(
              ChatsState.Loaded(listOf(row)),
              ChatsActions(
                onPickCharacter = {},
                onOpen = navigator::pickChat,
                onRetry = {},
              ),
              selected = null,
              times = times,
            )
          }
        }
      }
    }
  }
}
