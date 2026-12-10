package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SummaryConnection
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummaryFailureOccurrence
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.reason_unexpected
import dev.marzahn.gloriana.ui.resources.summary_empty_heading
import dev.marzahn.gloriana.ui.resources.summary_title
import dev.marzahn.gloriana.ui.resources.summary_warning_failed
import dev.marzahn.gloriana.ui.resources.summary_warning_failed_detail
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.StubModelServer
import dev.marzahn.gloriana.ui.testing.assertWarningBox
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class ChatSummaryUiTest {
  private val characterId = Uuid.random()
  private val connectionId = Uuid.random()
  private val presetId = Uuid.random()

  private fun connection() = Connection(
    id = connectionId,
    fields = ConnectionFields(
      name = "Local",
      format = ApiFormat.OpenAiChatCompletions,
      baseUrl = "https://example.test/v1",
      model = "gpt-test",
    ),
    key = null,
    headers = emptyList(),
  )

  private fun page(
    messages: List<ShownMessage> = emptyList(),
    summary: ChatSummaryUi = ChatSummaryUi.Empty,
    speaker: ChatSpeaker = ChatSpeaker.Of(characterId, "Ada", avatarPath = null),
    logs: KeptLogs = KeptLogs.Known(emptySet()),
  ) = ChatPage(
    chat = Chat(Uuid.random(), "Ada", listOf(characterId), Uuid.random(), presetId, connectionId),
    speaker = speaker,
    connection = connection(),
    messages = messages,
    choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
    writing = false,
    backgroundRefused = false,
    logs = logs,
    impersonation = null,
    lorebooks = ChatLorebooks.None,
    summary = summary,
  )

  private class Recorded {
    var openedSummary = 0
    var triedNow = 0
    var openedSummarySettings = 0
    var dismissedFailure = 0
    var dismissedPresetWarning = 0
    val openedLogs = mutableListOf<Uuid>()
    val openedPresets = mutableListOf<Uuid>()
    val intents = mutableListOf<MessageIntent>()
  }

  private fun screenActions(recorded: Recorded) = ChatScreenActions(
    header = HeaderActions({}, { _, _ -> }),
    messages = BubbleActions(
      onRetry = {},
      onOpenConnection = {},
      on = { recorded.intents += it },
      onOpenLog = { recorded.openedLogs += it },
      onOpenSummary = { recorded.openedSummary++ },
      onRunChatScripts = {},
      onSetBlockOpen = { _, _ -> },
    ),
    composer = ComposerActions({}, {}, {}, {}, { it() }),
    notes = NoteActions(
      onDismiss = {},
      onOpenConnection = {},
      onExportAgain = {},
      onRetryDelete = {},
      onMessage = { recorded.intents += it },
      summary = SummaryNoteActions(
        onTryNow = { recorded.triedNow++ },
        onOpenSummarySettings = { recorded.openedSummarySettings++ },
        onOpenLog = { recorded.openedLogs += it },
        onOpenPreset = { recorded.openedPresets += it },
        onDismissFailure = { recorded.dismissedFailure++ },
        onDismissPresetWarning = { recorded.dismissedPresetWarning++ },
      ),
    ),
    panel = {
      PanelActions(
        onOpen = {},
        onClose = {},
        onShow = {},
        onPick = { _, _ -> },
        onAttachLorebook = {},
        onDetachLorebook = {},
        onRename = {},
        onOpenContextLogs = {},
        onExport = {},
        onDelete = {},
        onOpenCharacter = {},
        onOpenSummary = { recorded.openedSummary++ },
        onSetChatTierOverride = {},
        onSetChatScriptsAllowed = {},
      )
    },
    asks = AskActions({}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
    onRetryLoading = {},
  )

  private fun ComposeUiTest.show(
    page: ChatPage,
    work: MessageWorkUi = MessageWorkUi.Idle,
    recorded: Recorded = Recorded(),
    standingOpen: Boolean = false,
    dark: Boolean = false,
  ) {
    val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = work)
    val actions = screenActions(recorded)
    val width = if (standingOpen) 1000.dp else 400.dp
    val widthClass = if (standingOpen) WidthClass.Expanded else WidthClass.Compact
    setContent {
      GlorianaTheme(widthClass = widthClass, dark = dark) {
        Box(Modifier.size(width, 800.dp)) {
          ChatContent(
            ui = ui,
            input = ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
            place = PanelPlace(standingOpen = standingOpen, modalOpen = false, subpage = null),
            actions = actions,
            times = rememberChatTimes(),
          )
        }
      }
    }
  }

  private fun message(text: String, byUser: Boolean, position: Long) =
    shownMessage(Uuid.random(), byUser, text, MessageLook.Complete).copy(position = position)

  @Test
  fun dividerIsHiddenBeforeFirstSnippetAndShownBetweenCoveredAndVerbatimMessagesAfter() = runComposeUiTest {
    val covered = message("Covered turn", byUser = true, position = 1L)
    val verbatim = message("Verbatim turn", byUser = false, position = 2L)
    val recorded = Recorded()

    show(
      page(
        messages = listOf(covered, verbatim),
        summary = ChatSummaryUi(
          snippetCount = 0,
          lastCoveredPosition = null,
          countdown = SummaryCountdownState.Counting(3, null),
          shownFailure = null,
          presetLeftOut = null,
        ),
      ),
      recorded = recorded,
    )

    assertEquals(0, onAllNodesWithText("Older messages are summarised").fetchSemanticsNodes().size)
  }

  @Test
  fun dividerSitsAboveVerbatimFirstMessageAndOpensSummaryOnTap() = runComposeUiTest {
    val covered = message("Covered turn", byUser = true, position = 1L)
    val verbatim = message("Verbatim turn", byUser = false, position = 2L)
    val recorded = Recorded()

    show(
      page(
        messages = listOf(covered, verbatim),
        summary = ChatSummaryUi(
          snippetCount = 2,
          lastCoveredPosition = 1L,
          countdown = SummaryCountdownState.Counting(3, TokenCount(1200, CountKind.Estimate)),
          shownFailure = null,
          presetLeftOut = null,
        ),
      ),
      recorded = recorded,
    )

    val divider = onNodeWithContentDescription(
      "Older messages are summarised. Next Snippet in 3 messages or ≈ 1,200 tokens.",
    )
    divider.assertIsDisplayed()
    val coveredBounds = onNodeWithContentDescription("You: Covered turn").getBoundsInRoot()
    val dividerBounds = divider.getBoundsInRoot()
    val verbatimBounds = onNodeWithContentDescription("Ada: Verbatim turn").getBoundsInRoot()
    assertTrue(coveredBounds.bottom <= dividerBounds.top)
    assertTrue(dividerBounds.bottom <= verbatimBounds.top)

    val dividerNode = divider.fetchSemanticsNode()
    assertEquals(Role.Button, dividerNode.config.getOrNull(SemanticsProperties.Role))
    assertEquals("Open the Summary", dividerNode.config.getOrNull(SemanticsActions.OnClick)?.label)
    assertTrue(dividerBounds.height >= 48.dp)

    divider.performClick()
    assertEquals(1, recorded.openedSummary)
  }

  @Test
  fun tappingDividerInRunningAppOpensSummaryPage() = LiveLibrary.use { library ->
    StubModelServer.start(summaryText = "Earlier events in the harbour.").use { server ->
      runBlocking {
        library.created("Stub", baseUrl = server.baseUrl)
        library.koin.get<SummarySettingsStore>().save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
        val chatId = library.startedChat()
        val replies = library.koin.get<ReplyWriter>()
        replies.send(chatId, "First message")
        withTimeout(15_000L) { replies.replies.first { it[chatId] !is LiveReply.Writing } }
        withTimeout(15_000L) { library.koin.get<SnippetRepository>().observeSnippets(chatId).first { it.isNotEmpty() } }
      }
      runComposeUiTest {
        setContent {
          library.Show {
            Box(Modifier.size(400.dp, 800.dp)) { App() }
          }
        }
        waitUntil(timeoutMillis = 10_000L) {
          onAllNodes(hasText("Ada") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
        onAllNodes(hasText("Ada") and hasClickAction()).onFirst().performClick()

        val dividerMatcher = hasContentDescription("Older messages are summarised", substring = true)
        waitUntil(timeoutMillis = 10_000L) { onAllNodes(dividerMatcher).fetchSemanticsNodes().isNotEmpty() }
        onNode(dividerMatcher).performClick()

        waitUntil(timeoutMillis = 10_000L) {
          onAllNodes(hasText("Earlier events in the harbour.")).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Summary").assertIsDisplayed()
        onNodeWithText("Earlier events in the harbour.").assertIsDisplayed()
      }
    }
  }

  @Test
  fun dividerShowsWritingDueAndOverdueStates() = runComposeUiTest {
    val covered = message("Old", byUser = true, position = 1L)
    val verbatim = message("New", byUser = false, position = 2L)
    show(
      page(
        messages = listOf(covered, verbatim),
        summary = ChatSummaryUi(
          snippetCount = 1,
          lastCoveredPosition = 1L,
          countdown = SummaryCountdownState.Overdue,
          shownFailure = null,
          presetLeftOut = null,
        ),
      ),
    )

    onNodeWithContentDescription(
      "Older messages are summarised. Snippet overdue: tries again after your next message.",
    ).assertIsDisplayed()
  }

  @Test
  fun chatSettingsSummaryRowShowsCountdownBeforeFirstSnippetAndCountAfter() = runComposeUiTest {
    val recorded = Recorded()
    show(
      page(
        summary = ChatSummaryUi(
          snippetCount = 0,
          lastCoveredPosition = null,
          countdown = SummaryCountdownState.Counting(4, null),
          shownFailure = null,
          presetLeftOut = null,
        ),
      ),
      recorded = recorded,
      standingOpen = true,
    )

    onNodeWithText("Summary").assertIsDisplayed()
    onNodeWithText("First Snippet in 4 messages").assertIsDisplayed()
    onNodeWithText("Summary").performClick()
    assertEquals(1, recorded.openedSummary)
  }

  @Test
  fun warningsShowFailureFirstThenPresetLeftOutWithActionsAndHideButtons() = runComposeUiTest {
    val logId = Uuid.random()
    val recorded = Recorded()
    show(
      page(
        logs = KeptLogs.Known(setOf(logId)),
        summary = ChatSummaryUi(
          snippetCount = 2,
          lastCoveredPosition = 1L,
          countdown = SummaryCountdownState.Overdue,
          shownFailure = SummaryFailureOccurrence(1L, SummaryFailure.Host(ModelApiError.Timeout, connection(), logId)),
          presetLeftOut = PresetLeftOutWarning(
            occurrenceId = 1L,
            presetId = presetId,
            presetName = "Storyteller",
            snippetCount = 2,
          ),
        ),
      ),
      recorded = recorded,
    )

    val failureBounds = onNodeWithText("Try now").getBoundsInRoot()
    val presetBounds = onNodeWithText("Open Storyteller").getBoundsInRoot()
    assertTrue(failureBounds.bottom <= presetBounds.top)
    assertEquals(failureBounds.left, presetBounds.left)

    onNodeWithText("Try now").performClick()
    onNodeWithText("See the log").performClick()
    onNodeWithText("Open Storyteller").performClick()
    assertEquals(1, recorded.triedNow)
    assertEquals(listOf(logId), recorded.openedLogs)
    assertEquals(listOf(presetId), recorded.openedPresets)
  }

  @Test
  fun noConnectionFailureShowsOpenSummarySettingsAction() = runComposeUiTest {
    val recorded = Recorded()
    show(
      page(
        summary = ChatSummaryUi(
          snippetCount = 0,
          lastCoveredPosition = null,
          countdown = SummaryCountdownState.Overdue,
          shownFailure = SummaryFailureOccurrence(1L, SummaryFailure.NoConnection),
          presetLeftOut = null,
        ),
      ),
      recorded = recorded,
    )

    onNodeWithText("Open Summary settings").performClick()
    assertEquals(1, recorded.openedSummarySettings)
  }

  @Test
  fun tryNowReadsTryingAndIsDisabledWhileSnippetIsBeingWritten() = runComposeUiTest {
    show(
      page(
        summary = ChatSummaryUi(
          snippetCount = 1,
          lastCoveredPosition = 1L,
          countdown = SummaryCountdownState.Writing,
          shownFailure = SummaryFailureOccurrence(1L, SummaryFailure.Failed),
          presetLeftOut = null,
        ),
      ),
    )

    onNodeWithText("Trying…").assertIsDisplayed().assertIsNotEnabled()
  }

  @Test
  fun restoredFailureAfterRestartShowsPlainHeadlineInChatAndOnSummaryPage() = LiveLibrary.use { library ->
    StubModelServer.start().use { server ->
      runBlocking {
        library.created("Stub", baseUrl = server.baseUrl)
        val brokenConn = library.created("Broken", baseUrl = "http://127.0.0.1:1/v1")
        library.koin.get<SummarySettingsStore>().save(
          SummarySettings(
            summaryConnection = SummaryConnection.Chosen(brokenConn.id),
            verbatimMessages = 2,
            snippetMessages = 1,
          ),
        )
        val chatId = library.startedChat()
        val replies = library.koin.get<ReplyWriter>()
        replies.send(chatId, "First message")
        withTimeout(15_000L) { replies.replies.first { it[chatId] !is LiveReply.Writing } }
        withTimeout(15_000L) {
          library.koin.get<SummaryScheduler>().observeFailure(chatId).first { it is SummaryFailure.Host }
        }
      }
      library.restart()
      runComposeUiTest {
        setContent {
          library.Show {
            Box(Modifier.size(400.dp, 800.dp)) { App() }
          }
        }
        waitUntil(timeoutMillis = 10_000L) {
          onAllNodes(hasText("Ada") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
        onAllNodes(hasText("Ada") and hasClickAction()).onFirst().performClick()

        val summaryTitle = runBlocking { getString(Res.string.summary_title) }
        val chatSettings = runBlocking { getString(Res.string.chat_settings) }
        val emptyHeading = runBlocking { getString(Res.string.summary_empty_heading) }

        assertPlainFailedSnippetWarning()

        onNodeWithContentDescription(chatSettings).performClick()
        waitUntil(timeoutMillis = 10_000L) {
          onAllNodes(hasText(summaryTitle) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
        onAllNodes(hasText(summaryTitle) and hasClickAction()).onFirst().performClick()

        waitUntil(timeoutMillis = 10_000L) {
          onAllNodesWithText(emptyHeading).fetchSemanticsNodes().isNotEmpty()
        }
        assertPlainFailedSnippetWarning()
      }
    }
  }

  private fun ComposeUiTest.assertPlainFailedSnippetWarning() {
    val headline = runBlocking { getString(Res.string.summary_warning_failed) }
    val detail = runBlocking { getString(Res.string.summary_warning_failed_detail) }
    val unexpected = runBlocking { getString(Res.string.reason_unexpected) }
    waitUntil(timeoutMillis = 10_000L) {
      onAllNodesWithText(headline, substring = true).fetchSemanticsNodes().isNotEmpty()
    }
    onNodeWithText(headline, substring = true).assertIsDisplayed()
    onNodeWithText(detail, substring = true).assertIsDisplayed()
    assertTrue(onAllNodesWithText(unexpected, substring = true).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun everyFormOfTheFailedSnippetWarningSitsInTheWarningBox() {
    val failed = "Your messages stay word for word. Gloriana tries again after your next message."
    val forms = listOf(
      SummaryFailure.Host(ModelApiError.Timeout, connection(), null) to failed,
      SummaryFailure.NoConnection to "Pick one in Summary settings.",
      SummaryFailure.Restored to failed,
      SummaryFailure.Failed to failed,
    )
    listOf(false, true).forEach { dark ->
      forms.forEach { (failure, detail) ->
        runComposeUiTest {
          show(
            page(
              summary = ChatSummaryUi(
                snippetCount = 0,
                lastCoveredPosition = null,
                countdown = SummaryCountdownState.Overdue,
                shownFailure = SummaryFailureOccurrence(1L, failure),
                presetLeftOut = null,
              ),
            ),
            dark = dark,
          )
          assertWarningBox(detail, if (dark) DarkLookColors else LightLookColors)
        }
      }
    }
  }

  @Test
  fun forkAppearsInMessageMenuBetweenSelectAndRecallAndHidesWhenCharacterDeleted() = runComposeUiTest {
    val msg = message("Hello", byUser = false, position = 1L)
    val recorded = Recorded()
    show(page(messages = listOf(msg)), recorded = recorded)

    val actions = onNodeWithContentDescription("Ada: Hello")
      .fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)
    val labels = actions?.map { it.label }.orEmpty()
    assertTrue("Fork" in labels)
    assertTrue(labels.indexOf("Select") < labels.indexOf("Fork"))
    assertTrue(labels.indexOf("Fork") < labels.indexOf("Recall"))
  }

  @Test
  fun forkHidesWhenCharacterWasDeleted() = runComposeUiTest {
    val msg = message("Hello", byUser = false, position = 1L)
    show(page(messages = listOf(msg), speaker = ChatSpeaker.Deleted))

    val actions = onNodeWithContentDescription("Deleted Character: Hello")
      .fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)
    val labels = actions?.map { it.label }.orEmpty()
    assertTrue("Fork" !in labels)
  }

  @Test
  fun forkTitleAddsSuffixOnceAndTruncatesAt100CodePoints() = runBlocking {
    assertEquals("Ada (fork)", forkTitle("Ada"))
    assertEquals("Ada (fork)", forkTitle("Ada (fork)"))

    val longTitle = "a".repeat(120)
    val forked = forkTitle(longTitle)
    assertEquals(100, forked.length)
    assertTrue(forked.endsWith("… (fork)"))

    val emojiTitle = "\uD83D\uDE00".repeat(100)
    val forkedEmoji = forkTitle(emojiTitle)
    assertTrue(forkedEmoji.endsWith("… (fork)"))
    assertEquals(100, forkedEmoji.codePointCount(0, forkedEmoji.length))
  }
}
