package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.janitor.JanitorPreview
import dev.marzahn.gloriana.logic.janitor.JanitorResult
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock
import dev.marzahn.gloriana.ui.characters.fields.parseFieldMarkup
import dev.marzahn.gloriana.ui.characters.fields.rememberFieldBlocks
import dev.marzahn.gloriana.ui.components.SheetPhoneViewportHeight
import dev.marzahn.gloriana.ui.components.SheetPhoneWidth
import dev.marzahn.gloriana.ui.components.assertExpandedIn
import dev.marzahn.gloriana.ui.components.assertMonotonicWithoutOvershoot
import dev.marzahn.gloriana.ui.components.assertPartialIn
import dev.marzahn.gloriana.ui.components.assertSheetNeverOpensLargerThanRestingHeight
import dev.marzahn.gloriana.ui.components.assertTopSteady
import dev.marzahn.gloriana.ui.components.expandByDrag
import dev.marzahn.gloriana.ui.components.sampleTopsDuringOpening
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

private const val PREVIEW_NAME = "Artyom"
private const val PREVIEW_CREATOR = "Wren"
private const val DETAILS_DELAY_MS = 48L
private const val DRAG_SAMPLE_FRAMES = 40
private const val EXPAND_SWIPE_DURATION_MS = 300L
private const val COLLAPSE_SWIPE_DURATION_MS = 400L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class JanitorPreviewSheetTest {
  @Test
  fun previewOpensDirectlyToRestingHeightWithNoOvershootFrame() =
    assertPreviewNeverOpensLargerThanRestingHeight(
      initialDescription = longDescription(),
      loadedDescription = "${longDescription()}\n\nExtra details loaded from the card endpoint.",
    )

  @Test
  fun previewWithShortSummaryAndLongDetailsNeverOpensLargerThanRestingHeight() =
    assertPreviewNeverOpensLargerThanRestingHeight(
      initialDescription = "Short teaser.",
      loadedDescription = longDescription(),
    )

  @Test
  fun previewStaysWithinRestingHeightOnceDescriptionBlocksArrive() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      val description = longDescription()
      val summary = previewSummary(description)
      val details = previewDetails(summary, description)

      mainClock.autoAdvance = false
      setContent {
        PreviewTestHost(JanitorPreviewDialogState(summary = summary, details = details, loadingDetails = false))
      }

      assertSheetNeverOpensLargerThanRestingHeight(PREVIEW_NAME)
      val restingBeforeBlocks = onNodeWithText(PREVIEW_NAME).assertPartialIn(SheetPhoneViewportHeight).top
      waitUntil(timeoutMillis = 5_000L) {
        onAllNodesWithText("Paragraph 1:", substring = true).fetchSemanticsNodes().isNotEmpty()
      }
      waitForIdle()
      onNodeWithText("Paragraph 1:", substring = true).assertIsDisplayed()
      val restingAfterBlocks = onNodeWithText(PREVIEW_NAME).assertPartialIn(SheetPhoneViewportHeight).top
      assertTrue(
        restingAfterBlocks >= restingBeforeBlocks - 0.5.dp,
        "Sheet grew taller after description blocks arrived: before=$restingBeforeBlocks after=$restingAfterBlocks",
      )
    }

  @Test
  fun previewTopStaysSteadyWhenDescriptionShrinksToFewerLines() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      val markupHeavyDescription = markupHeavyOneLineDescription()
      val summary = previewSummary(markupHeavyDescription, tags = listOf("Male"))
      val parseGate = CompletableDeferred<Unit>()

      mainClock.autoAdvance = false
      setContent {
        PreviewTestHost(
          JanitorPreviewDialogState(summary = summary, loadingDetails = true),
          parseBlocks = { source ->
            parseGate.await()
            parseFieldMarkup(source)
          },
        )
      }

      val tops = sampleTopsDuringOpening(PREVIEW_NAME)
      assertTrue(
        onAllNodesWithText("One short visible line.", substring = true).fetchSemanticsNodes().isEmpty(),
        "Placeholder must still be showing before parse gate completes",
      )
      val restingWithPlaceholder = onNodeWithText(PREVIEW_NAME).assertPartialIn(SheetPhoneViewportHeight).top
      assertMonotonicWithoutOvershoot(tops, restingWithPlaceholder)
      assertTrue(
        restingWithPlaceholder <= SheetPhoneViewportHeight / 2 + 72.dp,
        "Placeholder resting height must stay at half-window, got top=$restingWithPlaceholder",
      )

      parseGate.complete(Unit)
      waitUntil(timeoutMillis = 5_000L) {
        onAllNodesWithText("One short visible line.", substring = true).fetchSemanticsNodes().isNotEmpty()
      }
      waitForIdle()
      val restingAfterParse = onNodeWithText(PREVIEW_NAME).assertPartialIn(SheetPhoneViewportHeight).top
      assertTopSteady(restingWithPlaceholder, restingAfterParse, "after placeholder was replaced by one visible line")
    }

  @Test
  fun previewTopStaysSteadyWhenMarkupHeavySummaryParsesToOneLine() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      val markupHeavyDescription = markupHeavyOneLineDescription()
      val summary = previewSummary(markupHeavyDescription, tags = listOf("Male"))
      val parseGate = CompletableDeferred<Unit>()

      mainClock.autoAdvance = false
      setContent {
        PreviewTestHost(
          JanitorPreviewDialogState(summary = summary, loadingDetails = true),
          parseBlocks = { source ->
            parseGate.await()
            parseFieldMarkup(source)
          },
        )
      }

      val tops = mutableListOf<Dp>()
      repeat(6) {
        mainClock.advanceTimeByFrame()
        if (onAllNodesWithText(PREVIEW_NAME).fetchSemanticsNodes().isNotEmpty()) {
          tops += onNodeWithText(PREVIEW_NAME).getBoundsInRoot().top
        }
      }
      assertTrue(
        tops.isNotEmpty(),
        "Sheet must be visible mid-enter while placeholder is shown",
      )
      assertTrue(
        onAllNodesWithText("One short visible line.", substring = true).fetchSemanticsNodes().isEmpty(),
        "Placeholder must still be showing mid-enter before parse lands",
      )

      parseGate.complete(Unit)
      tops += sampleTopsDuringOpening(PREVIEW_NAME)
      waitUntil(timeoutMillis = 5_000L) {
        onAllNodesWithText("One short visible line.", substring = true).fetchSemanticsNodes().isNotEmpty()
      }
      waitForIdle()
      val restingTop = onNodeWithText(PREVIEW_NAME).assertPartialIn(SheetPhoneViewportHeight).top
      assertMonotonicWithoutOvershoot(tops, restingTop)
      assertTopSteady(tops.last(), restingTop, "after mid-enter parse replaced placeholder with one visible line")
      assertTrue(
        restingTop <= SheetPhoneViewportHeight / 2 + 72.dp,
        "Short parsed description must stay at half-window resting height, got top=$restingTop",
      )
    }

  @Test
  fun previewTopStaysSteadyAsBlocksTagsPictureAndDetailsArriveLate() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      val summary = previewSummary(
        description = "Short teaser.",
        tags = emptyList(),
        avatarUrl = "https://ella.janitorai.com/avatars/artyom.png",
      )
      val lateDetails = lateDetailsFor(summary)
      val avatarGate = CompletableDeferred<ByteArray?>()
      var dialog by mutableStateOf(JanitorPreviewDialogState(summary = summary, loadingDetails = true))

      mainClock.autoAdvance = false
      setContent {
        PreviewTestHost(dialog, fetchAvatar = { avatarGate.await() })
      }

      val openingTops = sampleTopsDuringOpening(PREVIEW_NAME)
      val restingAfterOpen = onNodeWithText(PREVIEW_NAME).assertPartialIn(SheetPhoneViewportHeight).top
      assertMonotonicWithoutOvershoot(openingTops, restingAfterOpen)

      waitUntil(timeoutMillis = 5_000L) {
        onAllNodesWithText("Short teaser.", substring = true).fetchSemanticsNodes().isNotEmpty()
      }
      waitForIdle()
      assertTopSteady(restingAfterOpen, onNodeWithText(PREVIEW_NAME).getBoundsInRoot().top, "after summary blocks")

      dialog = dialog.copy(details = lateDetails, loadingDetails = false)
      waitUntil(timeoutMillis = 5_000L) {
        onAllNodesWithText("Paragraph 1:", substring = true).fetchSemanticsNodes().isNotEmpty()
      }
      waitForIdle()
      assertTopSteady(restingAfterOpen, onNodeWithText(PREVIEW_NAME).getBoundsInRoot().top, "after late details")

      avatarGate.complete(tinyPngBytes())
      waitForIdle()
      assertTopSteady(restingAfterOpen, onNodeWithText(PREVIEW_NAME).getBoundsInRoot().top, "after late picture")

      expandByDrag(onNodeWithText(PREVIEW_NAME), SheetPhoneViewportHeight)
      onNodeWithText(PREVIEW_NAME).assertExpandedIn(SheetPhoneViewportHeight)
    }

  @Test
  fun importButtonStaysSteadyFromLoadingThroughShortAndLongLoadedPreview() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value * 2f, SheetPhoneViewportHeight.value * 2f), Density(2f)) {
      val shortSummary = previewSummary(description = "Short teaser.", tags = emptyList())
      val shortDetails = previewDetails(shortSummary, "One short description.")
      val longDetails = lateDetailsFor(shortSummary)
      var dialog by mutableStateOf(JanitorPreviewDialogState(summary = shortSummary, loadingDetails = true))

      mainClock.autoAdvance = false
      setContent {
        PreviewTestHost(dialog, signedIn = true, windowInsets = WindowInsets(top = 60.dp, bottom = 48.dp))
      }

      sampleTopsDuringOpening(PREVIEW_NAME)
      val importButton = onNodeWithText("Import")
      val initialTop = importButton.assertIsDisplayed().getBoundsInRoot().top

      dialog = dialog.copy(details = shortDetails, loadingDetails = false)
      waitUntil(timeoutMillis = 5_000L) {
        onAllNodesWithText("One short description.", substring = true).fetchSemanticsNodes().isNotEmpty()
      }
      waitForIdle()
      assertTopSteady(initialTop, importButton.getBoundsInRoot().top, "after short description loaded")

      dialog = dialog.copy(details = longDetails, loadingDetails = false)
      waitUntil(timeoutMillis = 5_000L) {
        onAllNodesWithText("Paragraph 1:", substring = true).fetchSemanticsNodes().isNotEmpty()
      }
      waitForIdle()
      assertTopSteady(initialTop, importButton.getBoundsInRoot().top, "after long description loaded")

      assertTopSteadyWhile(importButton, initialTop, "expanding long preview") {
        onNodeWithText(PREVIEW_NAME).performTouchInput {
          swipeUp(
            startY = centerY,
            endY = centerY - SheetPhoneViewportHeight.toPx() / 2f,
            durationMillis = EXPAND_SWIPE_DURATION_MS,
          )
        }
      }
      onNodeWithText(PREVIEW_NAME).assertExpandedIn(SheetPhoneViewportHeight)

      assertTopSteadyWhile(importButton, initialTop, "collapsing long preview to partial") {
        onNodeWithText(PREVIEW_NAME).performTouchInput {
          swipeDown(
            startY = centerY,
            endY = centerY + SheetPhoneViewportHeight.toPx() / 2f,
            durationMillis = COLLAPSE_SWIPE_DURATION_MS,
          )
        }
      }
      onNodeWithText(PREVIEW_NAME).assertPartialIn(SheetPhoneViewportHeight)
    }

  private fun ComposeUiTest.assertTopSteadyWhile(
    node: SemanticsNodeInteraction,
    expectedTop: Dp,
    phase: String,
    drag: () -> Unit,
  ) {
    mainClock.autoAdvance = false
    drag()
    repeat(DRAG_SAMPLE_FRAMES) { frame ->
      mainClock.advanceTimeByFrame()
      assertTopSteady(expectedTop, node.getBoundsInRoot().top, "while $phase frame $frame")
    }
    mainClock.autoAdvance = true
    waitForIdle()
    assertTopSteady(expectedTop, node.getBoundsInRoot().top, "after $phase")
  }

  private fun assertPreviewNeverOpensLargerThanRestingHeight(
    initialDescription: String,
    loadedDescription: String,
  ) = runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
    val summary = previewSummary(initialDescription)
    val details = previewDetails(summary, loadedDescription)

    mainClock.autoAdvance = false
    setContent {
      var dialog by remember { mutableStateOf(JanitorPreviewDialogState(summary = summary, loadingDetails = true)) }
      LaunchedEffect(Unit) {
        delay(DETAILS_DELAY_MS)
        dialog = dialog.copy(details = details, loadingDetails = false)
      }
      PreviewTestHost(dialog)
    }

    assertSheetNeverOpensLargerThanRestingHeight(PREVIEW_NAME)
  }

  private fun previewSummary(
    description: String,
    tags: List<String> = listOf("Male", "AnyPOV", "Fluff", "Multiple"),
    avatarUrl: String? = null,
  ) = JanitorResult(
    id = "c-long",
    name = PREVIEW_NAME,
    creatorName = PREVIEW_CREATOR,
    creatorId = "u1",
    description = description,
    avatarUrl = avatarUrl,
    tags = tags,
    isNsfw = false,
    totalTokens = 500,
    chatCount = 10,
    messageCount = 100,
  )

  private fun previewDetails(summary: JanitorResult, description: String) = JanitorPreview(
    id = summary.id,
    name = summary.name,
    creatorName = summary.creatorName,
    creatorId = summary.creatorId,
    description = description,
    avatarUrl = null,
    tags = summary.tags + listOf("Switch", "Roommate", "College"),
    definitionHidden = false,
    allowProxy = true,
    hasPrivateLorebook = false,
  )

  private fun markupHeavyOneLineDescription(): String = buildString {
    append("""<div class="card-banner" style="padding:16px;margin:12px;border:1px solid #444">""")
    repeat(8) { append("<span data-meta=\"ignored-attribute-padding-for-placeholder\"></span>") }
    append("One short visible line.</div>")
  }

  private fun longDescription(): String = buildList {
    repeat(16) { index ->
      add("Paragraph ${index + 1}: A long character introduction that fills more than half the phone screen.")
    }
  }.joinToString("\n\n")

  private fun tinyPngBytes(): ByteArray = ByteArrayOutputStream().use { out ->
    ImageIO.write(BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", out)
    out.toByteArray()
  }

  private fun lateDetailsFor(summary: JanitorResult) = JanitorPreview(
    id = summary.id,
    name = summary.name,
    creatorName = summary.creatorName,
    creatorId = summary.creatorId,
    description = longDescription(),
    avatarUrl = summary.avatarUrl,
    tags = listOf("Male", "AnyPOV", "Fluff", "Multiple", "Switch", "Roommate", "College", "SlowBurn", "Modern"),
    definitionHidden = true,
    allowProxy = true,
    hasPrivateLorebook = false,
  )

  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  private fun PreviewTestHost(
    dialog: JanitorPreviewDialogState,
    signedIn: Boolean = false,
    windowInsets: WindowInsets = BottomSheetDefaults.modalWindowInsets,
    fetchAvatar: suspend (String) -> ByteArray? = { null },
    parseBlocks: (suspend (String) -> List<FieldBlock>)? = null,
  ) {
    val navigator = rememberShellNavigator(Destination.Library)
    GlorianaTheme(widthClass = WidthClass.of(SheetPhoneWidth)) {
      CompositionLocalProvider(LocalShellNavigator provides navigator) {
        JanitorPreviewSheet(
          preview = dialog,
          signedIn = signedIn,
          importingThisCard = false,
          anyImportRunning = false,
          failure = null,
          keysUnreadable = false,
          notice = null,
          fetchAvatar = fetchAvatar,
          onImport = {},
          onSignIn = {},
          onConsumeNotice = {},
          onDismiss = {},
          windowInsets = windowInsets,
          rememberBlocks = { source ->
            if (parseBlocks != null) {
              produceState<List<FieldBlock>?>(null, source, parseBlocks) { value = parseBlocks(source) }
            } else {
              rememberFieldBlocks(source)
            }
          },
        )
      }
    }
  }
}
