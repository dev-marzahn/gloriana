package dev.marzahn.gloriana.ui.summary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.StaleCause
import dev.marzahn.gloriana.logic.summary.SummaryCountdown
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummarySetupFingerprint
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.resources.reason_unexpected
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.see_the_log
import dev.marzahn.gloriana.ui.resources.summary_chat_read_only
import dev.marzahn.gloriana.ui.resources.summary_countdown_messages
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
import dev.marzahn.gloriana.ui.resources.summary_warning_stopped_detail
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.assertWarningBox
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.testing.touchBounds
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val SCREEN_WIDTH = 420.dp
private val SCREEN_HEIGHT = 900.dp
private val cutOff = SummaryFailure.CutOff(SummarySetupFingerprint("setup"))

@OptIn(ExperimentalTestApi::class)
@HeavyUi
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
      ).copy(edit = SnippetEdit(snippetId, savedText = "Original summary", typed = "Original summary")),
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
    assertEditorHasRoomForMoreThanOneLineOf("Original summary")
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

  private fun ComposeUiTest.assertEditorHasRoomForMoreThanOneLineOf(text: String) {
    val lineHeight = with(density) { textLayoutOf(text).layoutInput.style.lineHeight.toDp() }
    val editorHeight = onNode(hasSetTextAction()).getBoundsInRoot().height
    assertTrue(editorHeight >= lineHeight * 2, "the editor is $editorHeight tall, one line $lineHeight")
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
    ).copy(running = true, regenerationFailures = mapOf(snippetId to SummaryFailure.Failed))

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
      SummaryFailure.RequestFailed(ReplyFailure.Host(ModelApiError.Unreachable), conn, Uuid.random()) to failed,
      SummaryFailure.NoConnection to noConnection,
      SummaryFailure.Restored to failed,
      SummaryFailure.Failed to failed,
      cutOff to runBlocking { getString(Res.string.summary_warning_stopped_detail) },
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
  fun aStoppedChatSaysSoPromisesNoSummaryAndOffersTryNowWhetherOrNotASnippetIsDue() {
    listOf(8, 33).forEach { countedMessages ->
      runComposeUiTest {
        val page = samplePage(UuidV7IdFactory.newId(), chatFailure = cutOff, countedMessages = countedMessages)
        val intents = mutableListOf<SummaryIntent>()
        var settingsOpened = 0
        setContent {
          GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
            Box(Modifier.size(SCREEN_WIDTH, SCREEN_HEIGHT)) {
              SummaryContent(
                SummaryUiState.Shown(page),
                SummaryActions({}, { settingsOpened++ }, {}, {}, { intents += it }),
              )
            }
          }
        }

        onNodeWithText("Summarising has stopped").assertIsDisplayed()
        onNodeWithText("Every message is sent word for word.").assertIsDisplayed()
        onNodeWithText("Try now").performClick()
        onNodeWithText("Open Summary settings").performClick()
        assertEquals(listOf<SummaryIntent>(SummaryIntent.TryNow), intents)
        assertEquals(1, settingsOpened)
      }
    }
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
    val builtFrom = onNode(hasText("Built from 1 Snippet") and hasClickAction()).touchBounds()
    val edit = onNode(hasText(editLabel) and hasClickAction()).touchBounds()
    val textLeft = onNodeWithText("Merged overview of the early scenes.", useUnmergedTree = true).getBoundsInRoot().left
    val builtFromLabelLeft = onNodeWithText("Built from 1 Snippet", useUnmergedTree = true).getBoundsInRoot().left
    val editLabelLeft = onNodeWithText(editLabel, useUnmergedTree = true).getBoundsInRoot().left

    assertOn(builtFrom.bottom, edit.top, "Edit's touch target, right under that of Built from,")
    assertTrue(abs((editLabelLeft - textLeft).value) <= 1f, "Edit label at $editLabelLeft, text at $textLeft")
    assertTrue(abs((builtFromLabelLeft - textLeft).value) <= 1f, "Built from at $builtFromLabelLeft, text at $textLeft")
  }

  @Test
  fun nestedSourceShowsItsBorderLineUnobscuredByHoverOrFocusAndAlignsItsActionsAndPadding() {
    val nestedText = "First chapter summary text long enough to wrap across two lines inside the nested card."
    val nested = nestedSnippetWithChild(nestedText)
    val editLabel = runBlocking { getString(Res.string.edit) }
    val spoken = runBlocking { getString(Res.string.summary_spoken_group, 1, 1, 6) }
    listOf(false, true).forEach { dark ->
      assertNestedSourceCard(nested, nestedText, spoken, editLabel, dark)
    }
  }

  private fun assertNestedSourceCard(
    nested: SummarySnippet,
    nestedText: String,
    spoken: String,
    editLabel: String,
    dark: Boolean,
  ) = runComposeUiTest {
    val page = samplePage(UuidV7IdFactory.newId(), layers = listOf(SummaryLayer(1, listOf(nested))))
    val colors = if (dark) DarkLookColors else LightLookColors
    setContent {
      GlorianaTheme(dark = dark, widthClass = WidthClass.Compact) {
        Box(Modifier.width(SCREEN_WIDTH).background(colors.raised)) {
          SnippetCard(nested, page, SummaryActions({}, {}, {}, {}, {}), nested = true)
        }
      }
    }

    val card = onNode(hasContentDescription(spoken)).getBoundsInRoot()
    val textBounds = onNodeWithText(nestedText, useUnmergedTree = true).getBoundsInRoot()
    val builtFromLeft = onNodeWithText("Built from 1 Snippet", useUnmergedTree = true).getBoundsInRoot().left
    val editLeft = onNodeWithText(editLabel, useUnmergedTree = true).getBoundsInRoot().left
    val textLeft = textBounds.left
    assertTrue(abs((builtFromLeft - textLeft).value) <= 1f, "dark=$dark: Built from $builtFromLeft, text $textLeft")
    assertTrue(abs((editLeft - textLeft).value) <= 1f, "dark=$dark: Edit $editLeft, text $textLeft")

    val cardLeftPx = with(density) { card.left.toPx().roundToInt() }
    val cardTop = with(density) { card.top.toPx().roundToInt() }
    val cardBottom = with(density) { card.bottom.toPx().roundToInt() }
    val textLeftPx = with(density) { textLeft.toPx().roundToInt() }
    val resting = onRoot().captureToImage().toPixelMap()
    val midCardY = (cardTop + cardBottom) / 2
    val borderXs = (cardLeftPx until textLeftPx).filter { x -> resting[x, midCardY] == colors.border }
    assertTrue(borderXs.isNotEmpty(), "dark=$dark: no border line pixels found")
    val lineCols = borderXs.first()..borderXs.last()
    val lineInnerEdge = with(density) { (lineCols.last + 1).toDp() }
    val startPadding = textLeft - lineInnerEdge
    val endPadding = card.right - textBounds.right
    assertTrue(abs((startPadding - endPadding).value) <= 1f, "dark=$dark: start $startPadding, end $endPadding")

    val cardRows = cardTop until cardBottom
    fun assertBorderIntact(stage: String) {
      val pixels = onRoot().captureToImage().toPixelMap()
      val broken = cardRows.flatMap { y ->
        lineCols.mapNotNull { x -> if (pixels[x, y] == colors.border) null else Triple(x, y, pixels[x, y]) }
      }
      assertTrue(broken.isEmpty(), "dark=$dark $stage: border pixels altered: ${broken.take(5)}")
    }

    assertBorderIntact("resting")
    listOf("Built from 1 Snippet", editLabel).forEach { label ->
      val button = onNode(hasText(label) and hasClickAction())
      button.performMouseInput { enter(center) }
      button.requestFocus()
      mainClock.advanceTimeBy(500)
      waitForIdle()
      val pixels = onRoot().captureToImage().toPixelMap()
      val bounds = button.fetchSemanticsNode().boundsInRoot
      val midY = ((bounds.top + bounds.bottom) / 2f).roundToInt()
      val gap = (lineCols.last + 1) until textLeftPx
      assertTrue(gap.any { x -> pixels[x, midY] == colors.accent }, "dark=$dark $label: no focus ring")
      val expectedFill =
        colors.text.copy(alpha = ElizabethTokens.stateLayerFocus).compositeOver(resting[textLeftPx - 2, midY])
      assertTrue(
        pixels[textLeftPx - 2, midY].near(expectedFill),
        "dark=$dark $label: expected Ghost focus layer $expectedFill, was ${pixels[textLeftPx - 2, midY]}",
      )
      assertBorderIntact("hovered+focused $label")
      button.performMouseInput { exit() }
    }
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
  fun settingsSitsUnderTheStatusTextsSoTheCountdownFitsOneLineOnAPhone() = runComposeUiTest {
    setContent {
      GlorianaTheme(dark = false, widthClass = WidthClass.Compact) {
        Box(Modifier.size(360.dp, SCREEN_HEIGHT)) {
          SummaryContent(
            SummaryUiState.Shown(
              samplePage(chatId = UuidV7IdFactory.newId(), countedMessages = 8),
            ),
            SummaryActions({}, {}, {}, {}, {}),
          )
        }
      }
    }

    val settingsLabel = runBlocking { getString(Res.string.destination_settings) }
    val countText = runBlocking { getPluralString(Res.plurals.summary_verbatim_count, 8, 8) }
    val countdownText = runBlocking { getPluralString(Res.plurals.summary_countdown_messages, 25, 25) }
    val settingsBounds = onNode(hasText(settingsLabel) and hasClickAction()).getBoundsInRoot()
    val countdownBounds = onNodeWithText(countdownText).getBoundsInRoot()

    assertEquals(1, textLayoutOf(countText).lineCount)
    assertEquals(1, textLayoutOf(countdownText).lineCount)
    assertTrue(
      settingsBounds.top >= countdownBounds.bottom,
      "Settings ($settingsBounds) should sit under the countdown ($countdownBounds)",
    )
  }

  @Test
  fun theStatusPanelTakesTheHeightItsSkeletonHeldOnAPhone() = assertSkeletonHoldsPanelHeight(WidthClass.Compact)

  @Test
  fun theStatusPanelTakesTheHeightItsSkeletonHeldOnAWideWindow() = assertSkeletonHoldsPanelHeight(WidthClass.Expanded)

  private fun assertSkeletonHoldsPanelHeight(widthClass: WidthClass) = runComposeUiTest {
    val page = samplePage(chatId = UuidV7IdFactory.newId())
    setContent {
      GlorianaTheme(dark = false, widthClass = widthClass) {
        Column(Modifier.width(SCREEN_WIDTH)) {
          SummaryStatusPanel(page, onOpenSettings = {}, Modifier.testTag("panel"))
          SummaryStatusSkeleton(Modifier.testTag("skeleton"))
        }
      }
    }

    val panel = onNodeWithTag("panel").getBoundsInRoot().height
    val skeleton = onNodeWithTag("skeleton").getBoundsInRoot().height
    assertEquals(panel.value, skeleton.value, absoluteTolerance = 1f)
  }
}

private fun nestedSnippetWithChild(nestedText: String): SummarySnippet = SummarySnippet(
  id = UuidV7IdFactory.newId(),
  layer = 1,
  position = 0,
  text = nestedText,
  staleCause = null,
  edited = false,
  range = DisplayRange(1, 6),
  hiddenCount = 0,
  sources = listOf(
    SummarySnippet(
      id = UuidV7IdFactory.newId(),
      layer = 0,
      position = 0,
      text = "Innermost source summary.",
      staleCause = null,
      edited = false,
      range = DisplayRange(1, 3),
      hiddenCount = 0,
      sources = emptyList(),
    ),
  ),
)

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
    chatFailure = SummaryFailure.RequestFailed(ReplyFailure.Host(ModelApiError.Unreachable), conn, logId),
  ).copy(
    presetLeftOut = PresetLeftOut(presetId, "Storyteller", snippetCount = 1),
    keptLogs = setOf(logId),
  )
}

private fun samplePage(
  chatId: Uuid,
  readOnly: Boolean = false,
  layers: List<SummaryLayer> = emptyList(),
  chatFailure: SummaryFailure? = null,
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
    cutDue = countedMessages >= 33,
    snippetCount = layers.sumOf { it.snippets.size },
    lastCoveredPosition = null,
  ),
  running = false,
  regeneratingId = null,
  chatFailure = chatFailure,
  presetLeftOut = null,
  keptLogs = emptySet(),
  layers = layers,
  edit = null,
  regenerationFailures = emptyMap(),
  confirm = null,
)
