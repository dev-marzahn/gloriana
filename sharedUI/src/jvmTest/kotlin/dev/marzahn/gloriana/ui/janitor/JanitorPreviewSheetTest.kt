package dev.marzahn.gloriana.ui.janitor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.janitor.JanitorPreview
import dev.marzahn.gloriana.logic.janitor.JanitorResult
import dev.marzahn.gloriana.ui.components.SheetPhoneViewportHeight
import dev.marzahn.gloriana.ui.components.SheetPhoneWidth
import dev.marzahn.gloriana.ui.components.assertPartialIn
import dev.marzahn.gloriana.ui.components.assertSheetNeverOpensLargerThanRestingHeight
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.delay
import kotlin.test.Test
import kotlin.test.assertTrue

private const val PREVIEW_NAME = "Artyom"
private const val PREVIEW_CREATOR = "Wren"
private const val DETAILS_DELAY_MS = 48L

@OptIn(ExperimentalTestApi::class)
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
        val navigator = rememberShellNavigator(Destination.Library)
        val dialog = JanitorPreviewDialogState(summary = summary, details = details, loadingDetails = false)
        GlorianaTheme(widthClass = WidthClass.of(SheetPhoneWidth)) {
          CompositionLocalProvider(LocalShellNavigator provides navigator) {
            JanitorPreviewSheet(
              preview = dialog,
              signedIn = false,
              importingThisCard = false,
              anyImportRunning = false,
              failure = null,
              keysUnreadable = false,
              notice = null,
              fetchAvatar = { null },
              onImport = {},
              onSignIn = {},
              onConsumeNotice = {},
              onDismiss = {},
            )
          }
        }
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

  private fun assertPreviewNeverOpensLargerThanRestingHeight(
    initialDescription: String,
    loadedDescription: String,
  ) = runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
    val summary = previewSummary(initialDescription)
    val details = previewDetails(summary, loadedDescription)

    mainClock.autoAdvance = false
    setContent {
      val navigator = rememberShellNavigator(Destination.Library)
      var dialog by remember { mutableStateOf(JanitorPreviewDialogState(summary = summary, loadingDetails = true)) }
      LaunchedEffect(Unit) {
        delay(DETAILS_DELAY_MS)
        dialog = dialog.copy(details = details, loadingDetails = false)
      }
      GlorianaTheme(widthClass = WidthClass.of(SheetPhoneWidth)) {
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          JanitorPreviewSheet(
            preview = dialog,
            signedIn = false,
            importingThisCard = false,
            anyImportRunning = false,
            failure = null,
            keysUnreadable = false,
            notice = null,
            fetchAvatar = { null },
            onImport = {},
            onSignIn = {},
            onConsumeNotice = {},
            onDismiss = {},
          )
        }
      }
    }

    assertSheetNeverOpensLargerThanRestingHeight(PREVIEW_NAME)
  }

  private fun previewSummary(description: String) = JanitorResult(
    id = "c-long",
    name = PREVIEW_NAME,
    creatorName = PREVIEW_CREATOR,
    creatorId = "u1",
    description = description,
    avatarUrl = null,
    tags = listOf("Male", "AnyPOV", "Fluff", "Multiple"),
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

  private fun longDescription(): String = buildList {
    repeat(16) { index ->
      add("Paragraph ${index + 1}: A long character introduction that fills more than half the phone screen.")
    }
  }.joinToString("\n\n")
}
