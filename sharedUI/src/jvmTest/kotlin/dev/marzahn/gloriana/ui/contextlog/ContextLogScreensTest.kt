package dev.marzahn.gloriana.ui.contextlog

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.contextlog.CharacterPart
import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.logic.contextlog.ContextLogSummary
import dev.marzahn.gloriana.logic.contextlog.FiredLorebookEntry
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.rememberChatTimes
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.context_logs
import dev.marzahn.gloriana.ui.resources.host_said_closed
import dev.marzahn.gloriana.ui.resources.log_result_failed
import dev.marzahn.gloriana.ui.resources.reason_host_error
import dev.marzahn.gloriana.ui.resources.reply_failed
import dev.marzahn.gloriana.ui.resources.reply_failed_because
import dev.marzahn.gloriana.ui.resources.reply_step_after_restart
import dev.marzahn.gloriana.ui.resources.reply_step_host_error
import dev.marzahn.gloriana.ui.resources.context_log_error
import dev.marzahn.gloriana.ui.resources.context_log_gone
import dev.marzahn.gloriana.ui.resources.context_log_see_kept
import dev.marzahn.gloriana.ui.resources.context_logs_empty
import dev.marzahn.gloriana.ui.resources.context_logs_error
import dev.marzahn.gloriana.ui.resources.improve_writing_failed_because
import dev.marzahn.gloriana.ui.resources.log_collapsed
import dev.marzahn.gloriana.ui.resources.log_dropped_to_fit
import dev.marzahn.gloriana.ui.resources.log_estimate_line
import dev.marzahn.gloriana.ui.resources.log_expanded
import dev.marzahn.gloriana.ui.resources.log_fold_all
import dev.marzahn.gloriana.ui.resources.log_improving_draft
import dev.marzahn.gloriana.ui.resources.log_kind_improve_writing
import dev.marzahn.gloriana.ui.resources.log_lorebook_entries
import dev.marzahn.gloriana.ui.resources.log_name_writing_draft
import dev.marzahn.gloriana.ui.resources.log_name_writing_prompt
import dev.marzahn.gloriana.ui.resources.log_origin_composer
import dev.marzahn.gloriana.ui.resources.log_origin_writing_settings
import dev.marzahn.gloriana.ui.resources.log_prompt
import dev.marzahn.gloriana.ui.resources.log_speaker_greeting
import dev.marzahn.gloriana.ui.resources.log_unfold_all
import dev.marzahn.gloriana.ui.resources.log_used
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.show_all
import dev.marzahn.gloriana.ui.resources.show_less
import dev.marzahn.gloriana.ui.state.StoredValue
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.testing.backTo
import dev.marzahn.gloriana.ui.testing.hostSaying
import dev.marzahn.gloriana.ui.testing.hostSayingNothing
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ContextLogScreensTest {
  private class Recorded {
    var retries = 0
    var seeKept = 0
    val opened = mutableListOf<Uuid>()
  }

  private fun text(resource: StringResource, vararg args: Any) = runBlocking { getString(resource, *args) }

  private fun ComposeUiTest.showList(state: StoredValue<List<ContextLogSummary>>, recorded: Recorded = Recorded()) {
    val actions = ContextLogsActions(onBack = {}, onOpen = { recorded.opened += it }, onRetry = { recorded.retries++ })
    setContent { GlorianaTheme(WidthClass.of(400.dp)) { ContextLogsContent(state, actions, rememberChatTimes()) } }
  }

  private fun ComposeUiTest.showPage(
    start: ContextLogPageState,
    recorded: Recorded = Recorded(),
    openedFrom: LogOpenedFrom = LogOpenedFrom.ContextLogs,
  ) {
    setContent {
      var state by remember { mutableStateOf(start) }
      val actions = ContextLogActions(
        onBack = {},
        onShowLogs = { recorded.seeKept++ },
        onIntent = { intent ->
          when (intent) {
            ContextLogIntent.Retry -> recorded.retries++
            is ContextLogIntent.Folding -> (state as? ContextLogPageState.Shown)?.let {
              state = it.copy(folded = it.foldedAfter(intent))
            }
          }
        },
      )
      GlorianaTheme(WidthClass.of(400.dp)) { ContextLogContent(state, actions, rememberChatTimes(), openedFrom) }
    }
  }

  private fun shown(log: ContextLog = contextLog()) =
    ContextLogPageState.Shown(LoggedPage(log, LogFailureWords.AfterRestart()), folded = emptySet())

  private fun folding(state: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)

  @Test
  fun `the list offers a retry when the logs can't be read`() = runComposeUiTest {
    val recorded = Recorded()
    showList(StoredValue.CouldNotLoad, recorded)
    onNodeWithText(text(Res.string.context_logs_error), substring = true).assertIsDisplayed()
    onNode(hasText(text(Res.string.retry)) and hasClickAction()).performClick()
    assertEquals(1, recorded.retries)
  }

  @Test
  fun `a chat with no logs says so`() = runComposeUiTest {
    showList(StoredValue.Found(emptyList()))
    onNodeWithText(text(Res.string.context_logs_empty)).assertIsDisplayed()
  }

  @Test
  fun `each log is one button read with its kind, failure, latest message, count and model`() = runComposeUiTest {
    val recorded = Recorded()
    val failed = summary(failure = RequestFailure.Timeout, latest = "Is anyone there?")
    showList(StoredValue.Found(listOf(summary(), failed)), recorded)
    val spoken = "Reply, failed, Answering You: Is anyone there?, 1,240 tokens, stub-model"
    onNode(hasContentDescription(spoken, substring = true) and hasClickAction()).assertIsDisplayed().performClick()
    assertEquals(listOf(failed.id), recorded.opened)
  }

  @Test
  fun `a Continue names who it continues and an Impersonate names the Persona it writes as`() = runComposeUiTest {
    val continued = summary(kind = RequestKind.Continue, latest = "The lamp is lit.", writesAs = "Ada")
    val impersonated = summary(kind = RequestKind.Impersonate, writesAs = "Wren")
    showList(StoredValue.Found(listOf(continued, impersonated)))
    fun row(spoken: String) = onNode(hasContentDescription(spoken, substring = true))
    row("Continue, Continuing Ada: The lamp is lit., ").assertIsDisplayed()
    row("Impersonate, Writing your next message as Wren, ").assertIsDisplayed()
  }

  @Test
  fun `a Swipe answering the Character's message names the Character, not You`() = runComposeUiTest {
    val swiped = summary(kind = RequestKind.Swipe, latest = "Hello from the stub host", writesAs = "Ada")
      .copy(latestMessageBy = MessageRole.Character)
    showList(StoredValue.Found(listOf(swiped)))
    onNode(hasContentDescription("Swipe, Answering Ada: Hello from the stub host, ", substring = true))
      .assertIsDisplayed()
  }

  @Test
  fun `a Summarisation log shows its kind and summary sections`() = runComposeUiTest {
    val summarised = summary(kind = RequestKind.Summarisation, writesAs = "")
    showList(StoredValue.Found(listOf(summarised)))
    onNode(hasContentDescription("Summarisation, Writing a Snippet, ", substring = true)).assertIsDisplayed()
  }

  @Test
  fun `the page offers a retry when the log can't be read`() = runComposeUiTest {
    val recorded = Recorded()
    showPage(ContextLogPageState.CouldNotLoad, recorded)
    onNodeWithText(text(Res.string.context_log_error), substring = true).assertIsDisplayed()
    onNode(hasText(text(Res.string.retry)) and hasClickAction()).performClick()
    assertEquals(1, recorded.retries)
  }

  @Test
  fun `a removed log says it is gone and leads to the logs kept`() = runComposeUiTest {
    val recorded = Recorded()
    showPage(ContextLogPageState.Gone, recorded)
    onNodeWithText(text(Res.string.context_log_gone)).assertIsDisplayed()
    onNode(hasText(text(Res.string.context_log_see_kept)) and hasClickAction()).performClick()
    assertEquals(1, recorded.seeKept)
  }

  @Test
  fun `a section folds and unfolds its text`() = runComposeUiTest {
    showPage(shown())
    val description = onNode(hasContentDescription("Description, Character, 10 tokens"))
    description.performScrollTo().assert(folding(text(Res.string.log_expanded)))
    onNodeWithText("Ada keeps the lighthouse.").assertExists()
    description.performClick().assert(folding(text(Res.string.log_collapsed)))
    onNodeWithText("Ada keeps the lighthouse.").assertDoesNotExist()
    description.performClick()
    onNodeWithText("Ada keeps the lighthouse.").assertExists()
  }

  @Test
  fun `a panel heading without an audience reads as its title and leaves room for Fold all`() = runComposeUiTest {
    showPage(shown())
    val heading = onNode(isHeading() and hasText(text(Res.string.log_prompt))).performScrollTo()
    heading.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    val foldAll = onNode(hasText(text(Res.string.log_fold_all)) and hasClickAction()).assertIsDisplayed()
    val headingBounds = heading.fetchSemanticsNode().boundsInRoot
    val foldAllBounds = foldAll.fetchSemanticsNode().boundsInRoot
    assertTrue(headingBounds.right <= foldAllBounds.left, "$headingBounds should end before $foldAllBounds")
  }

  @Test
  fun `Fold all folds every section and then reads Unfold all`() = runComposeUiTest {
    showPage(shown())
    onNode(hasText(text(Res.string.log_fold_all)) and hasClickAction()).performScrollTo().performClick()
    onNodeWithText("Write the next reply.").assertDoesNotExist()
    onNodeWithText("Where did you leave the map?").assertDoesNotExist()
    onNode(hasText(text(Res.string.log_unfold_all)) and hasClickAction()).performClick()
    onNodeWithText("Write the next reply.").assertExists()
  }

  @Test
  fun `the chat history reads the greeting as Greeting and its count of messages`() = runComposeUiTest {
    showPage(shown())
    onNode(hasContentDescription("Chat history, 2 messages, 20 tokens")).assertExists()
    onNodeWithText("2 messages", useUnmergedTree = true).assertExists()
    onNodeWithText("Chat history · 2 messages", useUnmergedTree = true).assertDoesNotExist()
    onNodeWithText(text(Res.string.log_speaker_greeting)).assertExists()
  }

  @Test
  fun `an estimated chat history reads about its tokens`() = runComposeUiTest {
    val history = listOf(greeting("The lamp is lit."), fromYou("Where is the map?"))
      .map { it.copy(count = estimated(12)) }
    showPage(shown(contextLog(sections = history)))
    onNode(hasContentDescription("Chat history, 2 messages, about 24 tokens")).assertExists()
  }

  @Test
  fun `only Preset, Lorebook and Character's note sections name the role they were sent as`() = runComposeUiTest {
    val sections = listOf(
      placed(LogOrigin.PresetEntry("Main Prompt"), "Write the next reply."),
      placed(LogOrigin.NewChat, "[Start a new chat]"),
      placed(LogOrigin.Character(CharacterPart.Description), "Ada keeps the lighthouse."),
      placed(LogOrigin.Persona("Sam"), "Sam is lost at sea."),
      placed(LogOrigin.Character(CharacterPart.CharacterNote), "Stay in the lamp room.", role = PromptRole.User),
      placed(LogOrigin.MarkedLore("World Info (before)", "Lighthouse"), "The lamp burns oil."),
    )
    showPage(shown(contextLog(sections = sections)))
    listOf(
      "Lighthouse, Lorebook at World Info (before) · system, 10 tokens",
      "Main Prompt, Preset entry · system, 10 tokens",
      "New chat, Preset · system, 10 tokens",
      "Description, Character, 10 tokens",
      "Sam, Persona, 10 tokens",
      "Character's note, Character · user, 10 tokens",
    ).forEach { onNode(hasContentDescription(it)).performScrollTo().assertIsDisplayed() }
  }

  @Test
  fun `a section whose EJS failed shows the error under its origin and its label ends with it`() = runComposeUiTest {
    val sections = listOf(
      placed(
        LogOrigin.PresetEntry("Main Prompt"),
        "Before <% if ( %>",
        ejsErrors = listOf(EjsError.Threw("Unexpected token", 2)),
      ),
      placed(LogOrigin.PresetEntry("Rules"), "Hi", ejsErrors = listOf(EjsError.Threw("x is not defined", null))),
      placed(
        LogOrigin.Character(CharacterPart.Description),
        "<% for (;;) {} %>",
        ejsErrors = listOf(EjsError.FieldOutOfTime),
      ),
      placed(
        LogOrigin.Character(CharacterPart.Scenario),
        "<% busy() %>",
        ejsErrors = listOf(EjsError.GenerationOutOfTime),
      ),
      placed(LogOrigin.Lorebook("Coast"), "<% grow() %>", ejsErrors = listOf(EjsError.OutOfMemory)),
    )
    showPage(shown(contextLog(sections = sections)))
    listOf(
      "Main Prompt, Preset entry · system, 10 tokens, EJS failed: Unexpected token (line 2). Sent as written.",
      "Rules, Preset entry · system, 10 tokens, EJS failed: x is not defined. Sent as written.",
      "Description, Character, 10 tokens, EJS stopped: it ran longer than 50 ms. Sent as written.",
      "Scenario, Character, 10 tokens, EJS stopped: this request's EJS ran longer than 500 ms. Sent as written.",
      "Coast, Lorebook · system, 10 tokens, EJS stopped: it used more than 32 MB. Sent as written.",
    ).forEach { onNode(hasContentDescription(it)).performScrollTo().assertIsDisplayed() }
    onNodeWithText("EJS failed: Unexpected token (line 2). Sent as written.", useUnmergedTree = true).assertExists()
    onNodeWithText("Before <% if ( %>").assertExists()
  }

  @Test
  fun `a section with two failed fields shows both errors and its label names both`() = runComposeUiTest {
    val errors = listOf(EjsError.Threw("a", null), EjsError.Threw("b", 1))
    val section = placed(LogOrigin.PresetEntry("Main Prompt"), "A", ejsErrors = errors)
    showPage(shown(contextLog(sections = listOf(section))))
    onNode(
      hasContentDescription(
        "Main Prompt, Preset entry · system, 10 tokens, EJS failed: a. Sent as written., " +
          "EJS failed: b (line 1). Sent as written.",
      ),
    ).assertExists()
    onNodeWithText("EJS failed: a. Sent as written.", useUnmergedTree = true).assertExists()
    onNodeWithText("EJS failed: b (line 1). Sent as written.", useUnmergedTree = true).assertExists()
  }

  @Test
  fun `a section whose EJS rendered shows no error line`() = runComposeUiTest {
    showPage(shown())
    onNode(hasContentDescription("Description, Character, 10 tokens")).assertExists()
    onNodeWithText("EJS", substring = true, useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun `an exact count shows no estimate line`() = runComposeUiTest {
    showPage(shown())
    onNodeWithText(text(Res.string.log_estimate_line)).assertDoesNotExist()
    onNodeWithText(text(Res.string.log_dropped_to_fit)).assertExists()
    onNodeWithText(text(Res.string.log_lorebook_entries)).assertDoesNotExist()
  }

  @Test
  fun `an estimated total is marked and explained`() = runComposeUiTest {
    showPage(shown(contextLog(summary(total = estimated(1_240)))))
    onNodeWithText("≈ 1,240 of 8,000 tokens").assertExists()
    onNodeWithText(text(Res.string.log_estimate_line)).assertExists()
  }

  @Test
  fun `an exact total names its tokens once`() = runComposeUiTest {
    showPage(shown(contextLog(summary(total = exact(1_240)))))
    onNodeWithText("1,240 of 8,000 tokens").assertExists()
  }

  @Test
  fun `every header item but the last ends in its separator so no line starts with one`() = runComposeUiTest {
    showPage(shown())
    onNodeWithText("Stub host ·").assertExists()
    onNodeWithText("stub-model").assertExists()
    onNodeWithText("· Stub host").assertDoesNotExist()
  }

  @Test
  fun `a failed request's header ends in Failed after the model's separator`() = runComposeUiTest {
    showPage(shown(contextLog(summary(failure = RequestFailure.Timeout))))
    onNodeWithText("stub-model ·").assertExists()
    onNodeWithText("Failed").assertExists()
    onNodeWithText("· Failed").assertDoesNotExist()
  }

  @Test
  fun `a dropped message reads in full and a long one folds with Show all`() = runComposeUiTest {
    val long = (1..30).joinToString("\n") { "Line $it of the long goodbye." }
    showPage(shown(contextLog(dropped = listOf(greeting("The lamp is lit and the tide is high."), fromAda(long)))))
    onNodeWithText("The lamp is lit and the tide is high.").performScrollTo().assertIsDisplayed()
    onNodeWithText(long).assertExists()
    onNode(hasText(text(Res.string.show_all)) and hasClickAction()).performScrollTo().performClick()
    onNode(hasText(text(Res.string.show_less)) and hasClickAction()).assertExists()
  }

  @Test
  fun `dropped messages and fired entries get their own parts`() = runComposeUiTest {
    val dropped = listOf(greeting("The lamp is lit."), fromAda("The tide is high."))
    val fired = listOf(FiredLorebookEntry("The lighthouse", "Coast", listOf("lamp")))
    showPage(shown(contextLog(dropped = dropped, fired = fired)))
    onNodeWithText(text(Res.string.log_lorebook_entries)).performScrollTo().assertIsDisplayed()
    onNodeWithText("The lighthouse").assertExists()
    onNodeWithText("lamp").assertExists()
    onNodeWithText("The tide is high.").performScrollTo().assertIsDisplayed()
  }

  private val homeBox = Connection(
    Uuid.random(),
    ConnectionFields("Home box", ApiFormat.OpenAiChatCompletions, "https://example.com/v1", "small-7b"),
    key = null,
    headers = emptyList(),
  )

  private fun failedPage(words: LogFailureWords) = ContextLogPageState.Shown(
    LoggedPage(contextLog(summary(failure = RequestFailure.HostError)), words),
    folded = emptySet(),
  )

  @Test
  fun `a failed request's Result reads the chat's words with the host's whole message`() = runComposeUiTest {
    val message = "The model small-7b is not loaded. ".repeat(8).trim()
    val error = ReplyFailure.Host(ModelApiError.HostError(500, hostSaying(message)))
    showPage(failedPage(LogFailureWords.Held(error, homeBox, hadText = false)))
    val result = listOf(
      text(Res.string.log_result_failed),
      text(Res.string.reply_failed_because, text(Res.string.reason_host_error, "500")),
      text(Res.string.host_said_closed, message),
      text(Res.string.reply_step_host_error, "Home box"),
    ).joinToString(" ")
    onNodeWithText(result).performScrollTo().assertIsDisplayed()
  }

  @Test
  fun `after a restart a failed request's Result reads the restart words`() = runComposeUiTest {
    showPage(failedPage(LogFailureWords.AfterRestart(homeBox)))
    val result = listOf(
      text(Res.string.log_result_failed),
      text(Res.string.reply_failed),
      text(Res.string.reply_step_after_restart, "Home box"),
    ).joinToString(" ")
    onNodeWithText(result).performScrollTo().assertIsDisplayed()
  }

  @Test
  fun `after a restart a failed summary's Result points to Summary settings and names no Connection`() =
    runComposeUiTest {
      val log = contextLog(summary(failure = RequestFailure.HostError, kind = RequestKind.Summarisation))
      showPage(ContextLogPageState.Shown(LoggedPage(log, LogFailureWords.AfterRestart(homeBox)), folded = emptySet()))
      val result = listOf(
        text(Res.string.log_result_failed),
        "The Snippet failed.",
        "Retry, or check the Connection in Summary settings if it keeps happening.",
      ).joinToString(" ")
      onNodeWithText(result).performScrollTo().assertIsDisplayed()
    }

  @Test
  fun `a log opened from the chat goes back to Chat`() = runComposeUiTest {
    showPage(shown(), openedFrom = LogOpenedFrom.Chat)
    onNode(backTo(Res.string.back_to_chat)).assertExists()
    onNode(backTo(Res.string.context_logs)).assertDoesNotExist()
  }

  @Test
  fun `an Improve writing log uses its own words and omits the Used part`() = runComposeUiTest {
    val draft = "helo i ran fast"
    val logSummary = summary(kind = RequestKind.ImproveWriting, latest = draft, writesAs = "")
    showList(StoredValue.Found(listOf(logSummary)))
    onNodeWithText(text(Res.string.log_kind_improve_writing), useUnmergedTree = true).assertIsDisplayed()
    onNodeWithText(text(Res.string.log_improving_draft, draft), useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun `an Improve writing log page names Prompt and Your draft with their origins and omits Used`() = runComposeUiTest {
    val draft = "helo i ran fast"
    val logSummary = summary(
      kind = RequestKind.ImproveWriting,
      latest = draft,
      failure = RequestFailure.HostError,
      writesAs = "",
    )
    val log = contextLog(
      summary = logSummary,
      sections = listOf(
        placed(LogOrigin.WritingPrompt, "Improve the writing.", role = PromptRole.System),
        placed(LogOrigin.WritingDraft, draft, role = PromptRole.User),
      ),
    )
    val error = ReplyFailure.Host(ModelApiError.HostError(500, hostSayingNothing))
    val page = LoggedPage(log, LogFailureWords.Held(error, homeBox, hadText = false))
    showPage(ContextLogPageState.Shown(page, emptySet()))
    onNodeWithText(text(Res.string.log_kind_improve_writing)).assertIsDisplayed()
    onNodeWithText(text(Res.string.log_used)).assertDoesNotExist()
    onNodeWithText(text(Res.string.log_name_writing_prompt), useUnmergedTree = true).assertExists()
    onNodeWithText(
      text(Res.string.log_origin_writing_settings),
      substring = true,
      useUnmergedTree = true,
    ).assertExists()
    onNodeWithText(text(Res.string.log_name_writing_draft), useUnmergedTree = true).assertExists()
    onNodeWithText(text(Res.string.log_origin_composer), substring = true, useUnmergedTree = true).assertExists()
    onNodeWithText(
      text(Res.string.improve_writing_failed_because, text(Res.string.reason_host_error, "500")),
      substring = true,
    ).performScrollTo().assertIsDisplayed()
  }
}
