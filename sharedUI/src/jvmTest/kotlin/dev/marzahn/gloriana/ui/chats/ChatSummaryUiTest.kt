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
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummaryFailureOccurrence
import dev.marzahn.gloriana.logic.summary.SummaryRunProgress
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.logic.summary.SummarySetupFingerprint
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.reason_unexpected
import dev.marzahn.gloriana.ui.resources.summary_empty_heading
import dev.marzahn.gloriana.ui.resources.summary_title
import dev.marzahn.gloriana.ui.resources.summary_warning_failed
import dev.marzahn.gloriana.ui.resources.summary_warning_failed_detail
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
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
  private val connectionId = Uuid.random()
  private val presetId = Uuid.random()
  private val chat = testChat(presetId = presetId, connectionId = connectionId)
  private val cutOff = SummaryFailure.CutOff(SummarySetupFingerprint("setup"))

  private fun timedOut(logId: Uuid) =
    SummaryFailure.RequestFailed(ReplyFailure.Host(ModelApiError.Timeout), connection(), logId)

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
  ) = testChatPage(
    messages = messages,
    chat = chat,
  ).copy(
    connection = connection(),
    summary = summary,
  )

  private class Recorded {
    val intents = mutableListOf<ChatIntent>()
    val opened = mutableListOf<ChatTarget>()
  }

  private fun screenActions(recorded: Recorded): ChatScreenActions {
    val chat = ChatPageActions(on = recorded.intents::add, open = recorded.opened::add)
    return testChatScreenActions.copy(chat = chat, panel = { testPanelActions.copy(chat = chat) })
  }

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

  @HeavyUi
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

  @HeavyUi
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
    assertTrue(dividerBounds.height >= PlatformMinimumTouchTarget)

    divider.performClick()
    assertEquals(listOf<ChatTarget>(ChatTarget.Summary), recorded.opened)
  }

  @HeavyUi
  @Test
  fun tappingDividerInRunningAppOpensSummaryPage() = LiveLibrary.use { library ->
    StubModelServer.start(summaryText = "Earlier events in the harbour.").use { server ->
      runBlocking { library.startedChatWithASnippet(server) }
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

  @HeavyUi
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

  @HeavyUi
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
    assertEquals(listOf<ChatTarget>(ChatTarget.Summary), recorded.opened)
  }

  @HeavyUi
  @Test
  fun warningsShowFailureFirstThenPresetLeftOutWithActionsAndHideButtons() = runComposeUiTest {
    val logId = Uuid.random()
    val recorded = Recorded()
    show(
      page(
        summary = ChatSummaryUi(
          snippetCount = 2,
          lastCoveredPosition = 1L,
          countdown = SummaryCountdownState.Overdue,
          shownFailure = SummaryFailureOccurrence(1L, timedOut(logId)),
          presetLeftOut = PresetLeftOutWarning(
            occurrenceId = 1L,
            presetId = presetId,
            presetName = "Storyteller",
            snippetCount = 2,
          ),
        ),
      ).copy(logs = KeptLogs.Known(setOf(logId))),
      recorded = recorded,
    )

    val failureBounds = onNodeWithText("Try now").getBoundsInRoot()
    val presetBounds = onNodeWithText("Open Storyteller").getBoundsInRoot()
    assertTrue(failureBounds.bottom <= presetBounds.top)
    assertEquals(failureBounds.left, presetBounds.left)

    onNodeWithText("Try now").performClick()
    onNodeWithText("See the log").performClick()
    onNodeWithText("Open Storyteller").performClick()
    assertEquals(listOf<ChatIntent>(ChatIntent.TrySummaryNow), recorded.intents)
    assertEquals(listOf<ChatTarget>(ChatTarget.Log(logId), ChatTarget.PresetInLibrary(presetId)), recorded.opened)
  }

  @HeavyUi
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
    assertEquals(listOf<ChatTarget>(ChatTarget.SummarySettings), recorded.opened)
  }

  @HeavyUi
  @Test
  fun aStoppedChatSaysSoOnItsDividerAndOffersTryNowAndSummarySettings() = runComposeUiTest {
    val recorded = Recorded()
    show(
      page(
        messages = listOf(
          message("Old", byUser = true, position = 1L),
          message("New", byUser = false, position = 2L),
        ),
        summary = ChatSummaryUi(
          snippetCount = 1,
          lastCoveredPosition = 1L,
          countdown = SummaryCountdownState.Stopped,
          shownFailure = SummaryFailureOccurrence(1L, cutOff),
          presetLeftOut = null,
        ),
      ),
      recorded = recorded,
    )

    onNodeWithContentDescription("Older messages are summarised. Summarising has stopped.").assertIsDisplayed()
    onNodeWithText("See the log").assertDoesNotExist()
    onNodeWithText("Try now").performClick()
    onNodeWithText("Open Summary settings").performClick()
    assertEquals(listOf<ChatIntent>(ChatIntent.TrySummaryNow), recorded.intents)
    assertEquals(listOf<ChatTarget>(ChatTarget.SummarySettings), recorded.opened)
  }

  @HeavyUi
  @Test
  fun tryNowKeepsItsLabelAndIsBusyAndDisabledWhileASnippetIsBeingWritten() = runComposeUiTest {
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

    onNodeWithText("Try now").assertIsDisplayed().assertIsNotEnabled().assert(hasStateDescription("In progress"))
  }

  @HeavyUi
  @Test
  fun restoredFailureAfterRestartShowsPlainHeadlineInChatAndOnSummaryPage() = LiveLibrary.use { library ->
    StubModelServer.start().use { server ->
      runBlocking {
        library.created("Stub", baseUrl = server.baseUrl)
        val brokenConn = library.created("Broken", baseUrl = "http://127.0.0.1:1/v1")
        library.koin.get<SummarySettingsStore>().save(
          SummarySettings(
            summaryConnection = ConnectionPick.Chosen(brokenConn.id),
            verbatimMessages = 2,
            snippetMessages = 1,
          ),
        )
        val chatId = library.startedChat()
        val replies = library.koin.get<ReplyWriter>()
        replies.send(chatId, "First message")
        withTimeout(15_000L) { replies.replies.first { it[chatId] !is LiveReply.Writing } }
        withTimeout(15_000L) {
          library.koin.get<SummaryRunProgress>().observeFailure(chatId).first { it is SummaryFailure.RequestFailed }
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
        onAllNodes(hasText(summaryTitle) and hasClickAction()).onFirst().performScrollTo().performClick()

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

  @HeavyUi
  @Test
  fun everyFormOfTheFailedSnippetWarningSitsInTheWarningBox() {
    val failed = "Your messages stay word for word. Gloriana tries again after your next message."
    val forms = listOf(
      timedOut(Uuid.random()) to failed,
      SummaryFailure.NoConnection to "Pick one in Summary settings.",
      SummaryFailure.Restored to failed,
      SummaryFailure.Failed to failed,
      cutOff to "Your messages stay word for word. Gloriana waits for Try now, or for your next message after you " +
        "change Summary settings or the Connection.",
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

  @HeavyUi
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

  @HeavyUi
  @Test
  fun forkHidesWhenCharacterWasDeleted() = runComposeUiTest {
    val msg = message("Hello", byUser = false, position = 1L)
    show(
      testChatPage(
        messages = listOf(msg),
        chat = chat.copy(characterIds = emptyList()),
      ).copy(connection = connection()),
    )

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
