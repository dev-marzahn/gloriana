package dev.marzahn.gloriana.ui.summary

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.StaleCause
import dev.marzahn.gloriana.logic.summary.SummaryCountdown
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.resources.reason_unexpected
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.see_the_log
import dev.marzahn.gloriana.ui.resources.summary_chat_read_only
import dev.marzahn.gloriana.ui.resources.summary_countdown_overdue
import dev.marzahn.gloriana.ui.resources.summary_status_overdue
import dev.marzahn.gloriana.ui.resources.summary_edit_empty
import dev.marzahn.gloriana.ui.resources.summary_empty_heading
import dev.marzahn.gloriana.ui.resources.summary_open_settings
import dev.marzahn.gloriana.ui.resources.summary_regenerate
import dev.marzahn.gloriana.ui.resources.summary_regenerate_confirm_title
import dev.marzahn.gloriana.ui.resources.summary_spoken_group
import dev.marzahn.gloriana.ui.resources.summary_stale_message
import dev.marzahn.gloriana.ui.resources.summary_stale_recalled
import dev.marzahn.gloriana.ui.resources.summary_stale_snippet
import dev.marzahn.gloriana.ui.resources.summary_tag_edited
import dev.marzahn.gloriana.ui.resources.summary_tag_stale
import dev.marzahn.gloriana.ui.resources.summary_title
import dev.marzahn.gloriana.ui.resources.summary_try_now
import dev.marzahn.gloriana.ui.resources.summary_verbatim_count
import dev.marzahn.gloriana.ui.resources.summary_warning_failed
import dev.marzahn.gloriana.ui.resources.summary_warning_failed_detail
import dev.marzahn.gloriana.ui.resources.summary_warning_no_connection_detail
import dev.marzahn.gloriana.ui.testing.assertWarningBox
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val SCREEN_WIDTH = 420.dp
private val SCREEN_HEIGHT = 900.dp

@OptIn(ExperimentalTestApi::class)
class SummaryScreenTest {
  @Test
  fun rendersLayersStaleMarksBuiltFromSourcesAndWarnings() = runComposeUiTest {
    val logId = UuidV7IdFactory.newId()
    val presetId = UuidV7IdFactory.newId()
    val page = layeredPageWithWarnings(logId, presetId)
    val intents = mutableListOf<SummaryIntent>()
    var openedPreset: Uuid? = null
    var openedLog: Uuid? = null

    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
          SummaryContent(
            SummaryUiState.Shown(page),
            SummaryActions({}, {}, { openedPreset = it }, { openedLog = it }, { intents += it }),
          )
        }
      }
    }

    onNodeWithText(runBlocking { getString(Res.string.summary_title) }).assertIsDisplayed()
    onNodeWithText("Layer 1").assertIsDisplayed()
    onNodeWithText("Messages 1–6").assertIsDisplayed()
    onNodeWithText("· 1 hidden left out").assertIsDisplayed()
    onNodeWithText(runBlocking { getString(Res.string.summary_tag_stale) }).assertIsDisplayed()
    onNodeWithText(runBlocking { getString(Res.string.summary_tag_edited) }).assertIsDisplayed()
    onNodeWithText(runBlocking { getString(Res.string.summary_stale_snippet) }).assertIsDisplayed()
    onNodeWithText("Merged overview of the early scenes.").assertIsDisplayed()

    onNodeWithText(runBlocking { getString(Res.string.summary_try_now) }).performClick()
    assertEquals<List<SummaryIntent>>(listOf(SummaryIntent.TryNow), intents)
    onNodeWithText(runBlocking { getString(Res.string.see_the_log) }).performClick()
    assertEquals(logId, openedLog)
    onNodeWithText("Open Storyteller").performClick()
    assertEquals(presetId, openedPreset)

    onNodeWithText("Built from 1 Snippet").performScrollTo().performClick()
    onNodeWithText("First chapter summary text.").performScrollTo().assertIsDisplayed()
    onNodeWithText(runBlocking { getString(Res.string.summary_stale_message) }).performScrollTo().assertIsDisplayed()
  }

  @Test
  fun inlineEditorRefusesEmptyEnablesSaveOnChangeAndConfirmsRegenerate() = runComposeUiTest {
    val chatId = UuidV7IdFactory.newId()
    val snippetId = UuidV7IdFactory.newId()
    val snippet = SummarySnippet(
      id = snippetId,
      layer = 0,
      position = 0,
      text = "Original summary",
      staleCause = null,
      edited = true,
      range = DisplayRange(1, 3),
      hiddenCount = 0,
      sources = emptyList(),
    )
    var current by mutableStateOf(
      samplePage(
        chatId = chatId,
        layers = listOf(SummaryLayer(0, listOf(snippet))),
        edit = SnippetEdit(snippetId, savedText = "Original summary", typed = "Original summary"),
      ),
    )

    setContent {
      GlorianaTheme(dark = true, widthClass = WidthClass.Compact) {
        Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
          SummaryContent(
            SummaryUiState.Shown(current),
            SummaryActions(
              onBack = {},
              onOpenSettings = {},
              onOpenPreset = {},
              onOpenLog = {},
              onIntent = { intent ->
                when (intent) {
                  is SummaryIntent.TypeEdit -> current = current.copy(
                    edit = current.edit?.copy(typed = intent.text, emptyError = false),
                  )
                  SummaryIntent.SaveEdit -> if (current.edit?.typed?.isBlank() == true) {
                    current = current.copy(edit = current.edit?.copy(emptyError = true))
                  }
                  else -> Unit
                }
              },
            ),
          )
        }
      }
    }

    onNode(hasText(runBlocking { getString(Res.string.save) }) and hasClickAction()).assertIsNotEnabled()
    assertTrue(onNode(hasSetTextAction()).getBoundsInRoot().height >= 72.dp)
    onNode(hasSetTextAction()).performTextReplacement("Updated summary")
    onNode(hasText(runBlocking { getString(Res.string.save) }) and hasClickAction()).assertIsEnabled()

    onNode(hasSetTextAction()).performTextReplacement("   ")
    onNode(hasText(runBlocking { getString(Res.string.save) }) and hasClickAction()).performClick()
    onNodeWithText(runBlocking { getString(Res.string.summary_edit_empty) }).assertIsDisplayed()

    current = current.copy(
      edit = null,
      confirm = SummaryConfirm.RegenerateEdited(snippetId, DisplayRange(1, 3)),
    )
    onNodeWithText(runBlocking { getString(Res.string.summary_regenerate_confirm_title) }).assertIsDisplayed()
  }

  @Test
  fun readOnlyAndEmptyStatesRenderExpectedCopyWithoutEditButtons() = runComposeUiTest {
    val chatId = UuidV7IdFactory.newId()
    val snippet = SummarySnippet(
      id = UuidV7IdFactory.newId(),
      layer = 0,
      position = 0,
      text = "Frozen summary",
      staleCause = null,
      edited = false,
      range = DisplayRange(1, 2),
      hiddenCount = 0,
      sources = emptyList(),
    )
    var current by mutableStateOf(
      samplePage(
        chatId = chatId,
        readOnly = true,
        layers = listOf(SummaryLayer(0, listOf(snippet))),
      ),
    )

    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
          SummaryContent(
            SummaryUiState.Shown(current),
            SummaryActions({}, {}, {}, {}, {}),
          )
        }
      }
    }

    onNodeWithText(runBlocking { getString(Res.string.summary_chat_read_only) }).assertIsDisplayed()
    val editLabel = runBlocking { getString(Res.string.edit) }
    val regenLabel = runBlocking { getString(Res.string.summary_regenerate) }
    assertTrue(onAllNodesWithText(editLabel).fetchSemanticsNodes().isEmpty())
    assertTrue(onAllNodesWithText(regenLabel).fetchSemanticsNodes().isEmpty())

    current = samplePage(
      chatId = chatId,
      readOnly = false,
      layers = emptyList(),
      chatFailure = SummaryFailure.NoConnection,
    )
    onNodeWithText(runBlocking { getString(Res.string.summary_empty_heading) }).assertIsDisplayed()
    onNodeWithText(runBlocking { getString(Res.string.summary_open_settings) }).assertIsDisplayed()
  }

  @Test
  fun regenerationRetryButtonIsDisabledWhileSummaryRuns() = runComposeUiTest {
    val chatId = UuidV7IdFactory.newId()
    val snippetId = UuidV7IdFactory.newId()
    val snippet = SummarySnippet(
      id = snippetId,
      layer = 0,
      position = 0,
      text = "Older text",
      staleCause = StaleCause.Changed,
      edited = false,
      range = DisplayRange(1, 3),
      hiddenCount = 0,
      sources = emptyList(),
    )
    val page = samplePage(
      chatId = chatId,
      layers = listOf(SummaryLayer(0, listOf(snippet))),
      running = true,
      regenerationFailures = mapOf(snippetId to SummaryFailure.Failed),
    )

    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
          SummaryContent(SummaryUiState.Shown(page), SummaryActions({}, {}, {}, {}, {}))
        }
      }
    }

    onNode(hasText(runBlocking { getString(Res.string.retry) }) and hasClickAction()).assertIsNotEnabled()
  }

  @Test
  fun everyFormOfTheFailedSnippetWarningSitsInTheWarningBox() {
    val conn = Connection(
      id = UuidV7IdFactory.newId(),
      fields = ConnectionFields("Main", ApiFormat.OpenAiChatCompletions, "https://example.test", "gpt-4o"),
      key = null,
      headers = emptyList(),
    )
    val failed = runBlocking { getString(Res.string.summary_warning_failed_detail) }
    val noConnection = runBlocking { getString(Res.string.summary_warning_no_connection_detail) }
    val forms = listOf(
      SummaryFailure.Host(ModelApiError.Unreachable, conn, null) to failed,
      SummaryFailure.NoConnection to noConnection,
      SummaryFailure.Restored to failed,
      SummaryFailure.Failed to failed,
    )
    listOf(false, true).forEach { dark ->
      runComposeUiTest {
        var current by mutableStateOf(samplePage(chatId = UuidV7IdFactory.newId()))
        setContent {
          GlorianaTheme(dark = dark, widthClass = WidthClass.Compact) {
            Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
              SummaryContent(SummaryUiState.Shown(current), SummaryActions({}, {}, {}, {}, {}))
            }
          }
        }
        forms.forEach { (failure, detail) ->
          current = samplePage(chatId = current.chatId, chatFailure = failure)
          waitForIdle()
          assertWarningBox(detail, if (dark) DarkLookColors else LightLookColors)
        }
      }
    }
  }

  @Test
  fun anOverdueSnippetReadsSnippetOverdueAloneOnTheStatusPanel() = runComposeUiTest {
    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
          SummaryContent(
            SummaryUiState.Shown(
              samplePage(chatId = UuidV7IdFactory.newId(), chatFailure = SummaryFailure.Failed, countedMessages = 33),
            ),
            SummaryActions({}, {}, {}, {}, {}),
          )
        }
      }
    }

    onNodeWithText(runBlocking { getString(Res.string.summary_status_overdue) }).assertIsDisplayed()
    val fullLine = runBlocking { getString(Res.string.summary_countdown_overdue) }
    assertTrue(onAllNodesWithText(fullLine, substring = true).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun snippetFootStacksBuiltFromOnTheActionsWithLabelsFlushToTheText() = runComposeUiTest {
    val page = layeredPageWithWarnings(UuidV7IdFactory.newId(), UuidV7IdFactory.newId())
    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
          SummaryContent(SummaryUiState.Shown(page), SummaryActions({}, {}, {}, {}, {}))
        }
      }
    }
    val editLabel = runBlocking { getString(Res.string.edit) }
    onNode(hasText(editLabel) and hasClickAction()).performScrollTo()
    val builtFrom = onNode(hasText("Built from 1 Snippet") and hasClickAction()).getBoundsInRoot()
    val edit = onNode(hasText(editLabel) and hasClickAction()).getBoundsInRoot()
    val textLeft = onNodeWithText("Merged overview of the early scenes.", useUnmergedTree = true).getBoundsInRoot().left
    val builtFromLabelLeft = onNodeWithText("Built from 1 Snippet", useUnmergedTree = true).getBoundsInRoot().left
    val editLabelLeft = onNodeWithText(editLabel, useUnmergedTree = true).getBoundsInRoot().left
    val touchTargetSlack = (48.dp - ButtonSize.Small.minHeight) / 2 + (48.dp - ButtonSize.Regular.minHeight) / 2

    val gap = edit.top - builtFrom.bottom
    assertTrue(abs((gap - touchTargetSlack).value) <= 1f, "gap $gap, touch-target slack $touchTargetSlack")
    assertTrue(abs((editLabelLeft - textLeft).value) <= 1f, "Edit label at $editLabelLeft, text at $textLeft")
    assertTrue(abs((builtFromLabelLeft - textLeft).value) <= 1f, "Built from at $builtFromLabelLeft, text at $textLeft")
  }

  @Test
  fun nestedSourceActionsStayClearOfTheSourceBorderLine() = runComposeUiTest {
    val page = layeredPageWithWarnings(UuidV7IdFactory.newId(), UuidV7IdFactory.newId())
    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
          SummaryContent(SummaryUiState.Shown(page), SummaryActions({}, {}, {}, {}, {}))
        }
      }
    }
    onNodeWithText("Built from 1 Snippet").performScrollTo().performClick()
    val editLabel = runBlocking { getString(Res.string.edit) }
    val nestedEdit = onAllNodes(hasText(editLabel) and hasClickAction())[0].performScrollTo()
    val sourceTextLeft = onNodeWithText("First chapter summary text.", useUnmergedTree = true).getBoundsInRoot().left

    val buttonLeft = nestedEdit.getBoundsInRoot().left
    assertTrue(buttonLeft >= sourceTextLeft - 1.dp, "nested Edit starts at $buttonLeft, source text at $sourceTextLeft")
  }

  @Test
  fun aSnippetStaleFromARecallNamesTheRecallInsteadOfAChangedMessage() = runComposeUiTest {
    val snippet = SummarySnippet(
      id = UuidV7IdFactory.newId(),
      layer = 0,
      position = 0,
      text = "Partly recalled summary",
      staleCause = StaleCause.Recalled,
      edited = false,
      range = DisplayRange(1, 2),
      hiddenCount = 0,
      sources = emptyList(),
    )
    val page = samplePage(UuidV7IdFactory.newId(), layers = listOf(SummaryLayer(0, listOf(snippet))))
    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
          SummaryContent(SummaryUiState.Shown(page), SummaryActions({}, {}, {}, {}, {}))
        }
      }
    }

    onNodeWithText(runBlocking { getString(Res.string.summary_tag_stale) }).assertIsDisplayed()
    onNodeWithText(runBlocking { getString(Res.string.summary_stale_recalled) }).assertIsDisplayed()
    onNodeWithText(runBlocking { getString(Res.string.summary_stale_message) }).assertDoesNotExist()
  }

  @Test
  fun snippetWithoutSourcesOrActionsEndsAtItsText() = runComposeUiTest {
    val snippet = SummarySnippet(
      id = UuidV7IdFactory.newId(),
      layer = 0,
      position = 0,
      text = "Frozen summary",
      staleCause = null,
      edited = false,
      range = DisplayRange(1, 2),
      hiddenCount = 0,
      sources = emptyList(),
    )
    val page = samplePage(
      UuidV7IdFactory.newId(),
      readOnly = true,
      layers = listOf(SummaryLayer(0, listOf(snippet))),
    )
    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
          SummaryContent(SummaryUiState.Shown(page), SummaryActions({}, {}, {}, {}, {}))
        }
      }
    }
    val spoken = runBlocking { getString(Res.string.summary_spoken_group, 0, 1, 2) }
    val card = onNode(hasContentDescription(spoken)).getBoundsInRoot()
    val range = onNodeWithText("Messages 1–2", useUnmergedTree = true).getBoundsInRoot()
    val text = onNodeWithText("Frozen summary", useUnmergedTree = true).getBoundsInRoot()

    val topInset = range.top - card.top
    val bottomInset = card.bottom - text.bottom
    assertTrue(
      abs((bottomInset - topInset).value) <= 1f,
      "card ends $bottomInset under its text, starts $topInset above",
    )
  }

  @Test
  fun restoredFailureShowsPlainHeadlineWithoutReason() = runComposeUiTest {
    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
          SummaryContent(
            SummaryUiState.Shown(
              samplePage(chatId = UuidV7IdFactory.newId(), chatFailure = SummaryFailure.Restored, countedMessages = 33),
            ),
            SummaryActions({}, {}, {}, {}, {}),
          )
        }
      }
    }

    val headline = runBlocking { getString(Res.string.summary_warning_failed) }
    val detail = runBlocking { getString(Res.string.summary_warning_failed_detail) }
    val unexpected = runBlocking { getString(Res.string.reason_unexpected) }
    onNodeWithText(headline, substring = true).assertIsDisplayed()
    onNodeWithText(detail, substring = true).assertIsDisplayed()
    assertTrue(onAllNodesWithText(unexpected, substring = true).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun settingsButtonSitsAtTheEndOfTheStatusPanelRowAtCompactWidth() = runComposeUiTest {
    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(360.dp, SCREEN_HEIGHT)) {
          SummaryContent(
            SummaryUiState.Shown(
              samplePage(chatId = UuidV7IdFactory.newId(), readOnly = true, countedMessages = 8),
            ),
            SummaryActions({}, {}, {}, {}, {}),
          )
        }
      }
    }

    val settingsLabel = runBlocking { getString(Res.string.destination_settings) }
    val countText = runBlocking { getPluralString(Res.plurals.summary_verbatim_count, 8, 8) }
    val subtitleText = runBlocking { getString(Res.string.summary_chat_read_only) }
    val settingsBounds = onNode(hasText(settingsLabel) and hasClickAction()).getBoundsInRoot()
    val countBounds = onNodeWithText(countText).getBoundsInRoot()
    val subtitleNode = onNodeWithText(subtitleText)
    val subtitleBounds = subtitleNode.getBoundsInRoot()
    val layouts = mutableListOf<TextLayoutResult>()
    subtitleNode.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)

    assertTrue(
      layouts.single().lineCount > 1,
      "Expected subtitle to wrap beside Settings at 360 dp, got ${layouts.single().lineCount} line(s)",
    )
    assertTrue(
      settingsBounds.left >= countBounds.right && settingsBounds.left >= subtitleBounds.right,
      "Settings ($settingsBounds) should sit to the right of count ($countBounds) and subtitle ($subtitleBounds)",
    )
    assertTrue(
      settingsBounds.top < subtitleBounds.bottom && settingsBounds.bottom > countBounds.top,
      "Settings ($settingsBounds) should share the row with count ($countBounds) and subtitle ($subtitleBounds)",
    )
  }
}

private fun layeredPageWithWarnings(logId: Uuid, presetId: Uuid): SummaryPage {
  val conn = Connection(
    id = UuidV7IdFactory.newId(),
    fields = ConnectionFields("Main", ApiFormat.OpenAiChatCompletions, "https://example.test", "gpt-4o"),
    key = null,
    headers = emptyList(),
  )
  val source = SummarySnippet(
    id = UuidV7IdFactory.newId(),
    layer = 0,
    position = 0,
    text = "First chapter summary text.",
    staleCause = StaleCause.Changed,
    edited = false,
    range = DisplayRange(1, 3),
    hiddenCount = 1,
    sources = emptyList(),
  )
  val parent = SummarySnippet(
    id = UuidV7IdFactory.newId(),
    layer = 1,
    position = 0,
    text = "Merged overview of the early scenes.",
    staleCause = StaleCause.Changed,
    edited = true,
    range = DisplayRange(1, 6),
    hiddenCount = 1,
    sources = listOf(source),
  )
  return samplePage(
    chatId = UuidV7IdFactory.newId(),
    layers = listOf(SummaryLayer(1, listOf(parent))),
    chatFailure = SummaryFailure.Host(ModelApiError.Unreachable, conn, logId),
    presetLeftOut = PresetLeftOut(presetId, "Storyteller", snippetCount = 1),
    keptLogs = setOf(logId),
  )
}

private fun samplePage(
  chatId: Uuid,
  readOnly: Boolean = false,
  layers: List<SummaryLayer> = emptyList(),
  running: Boolean = false,
  chatFailure: SummaryFailure? = null,
  presetLeftOut: PresetLeftOut? = null,
  keptLogs: Set<Uuid> = emptySet(),
  edit: SnippetEdit? = null,
  regenerationFailures: Map<Uuid, SummaryFailure> = emptyMap(),
  countedMessages: Int = 8,
): SummaryPage = SummaryPage(
  chatId = chatId,
  readOnly = readOnly,
  snippetMessages = 3,
  countdown = SummaryCountdown(
    countedMessages = countedMessages,
    threshold = 33,
    messagesUntilCut = 33 - countedMessages,
    tokenLimit = null,
    tokensUntilCut = null,
    cutDue = false,
    snippetCount = layers.sumOf { it.snippets.size },
    lastCoveredPosition = null,
  ),
  running = running,
  regeneratingId = null,
  chatFailure = chatFailure,
  presetLeftOut = presetLeftOut,
  keptLogs = keptLogs,
  layers = layers,
  edit = edit,
  regenerationFailures = regenerationFailures,
  confirm = null,
)
