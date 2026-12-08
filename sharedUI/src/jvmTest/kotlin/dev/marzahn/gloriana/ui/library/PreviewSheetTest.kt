package dev.marzahn.gloriana.ui.library

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.ui.characters.waitFor
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.open
import dev.marzahn.gloriana.ui.resources.start_chat
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val NAME = "Tamsin"
private const val CREATOR = "Wren"
private const val VERSION = "2.1"
private const val SHORT_DESCRIPTION = "Harbour pilot."
private const val OPENING_LINE = "Opening line of the long harbour chronicle."
private const val CLOSING_LINE = "Final line at the very end of the chronicle."
private const val MIDDLE_PARAGRAPHS = 24
private val PhoneWidth = 400.dp
private val TabletWidth = 700.dp
private val ShortViewportHeight = 640.dp
private val TallViewportHeight = 900.dp
private val GapTolerance = 2.dp
private val SectionGap = 16.dp
private val ExpectedAvatarHeight = 160.dp
private val ExpectedButtonHeight = 48.dp

@OptIn(ExperimentalTestApi::class)
class PreviewSheetTest {
  private fun longDescription(): String = buildList {
    add(OPENING_LINE)
    repeat(MIDDLE_PARAGRAPHS) { index ->
      add("Paragraph ${index + 1}: Tamsin keeps the lantern lit along the outer breakwater through every storm.")
    }
    add(CLOSING_LINE)
  }.joinToString("\n\n")

  private fun preview(description: String): CharacterPreview = CharacterPreview(
    id = Uuid.random(),
    name = NAME,
    creator = CREATOR,
    version = VERSION,
    description = description,
    avatarPath = null,
  )

  private fun ComposeUiTest.showPreview(width: Dp, description: String) {
    setContent {
      GlorianaTheme(widthClass = WidthClass.of(width)) {
        PreviewSheet(
          preview = preview(description),
          onOpen = {},
          onAvatar = {},
          onDismiss = {},
        )
      }
    }
  }

  private fun assertLongDescriptionScrollsWithPinnedActions(width: Dp) =
    runSkikoComposeUiTest(Size(width.value, ShortViewportHeight.value), Density(1f)) {
      val startChat = getString(Res.string.start_chat)
      val open = getString(Res.string.open)
      showPreview(width, longDescription())
      waitFor(hasText(OPENING_LINE))

      val nameBefore = onNodeWithText(NAME).assertIsDisplayed().getBoundsInRoot()
      val startBefore = onNodeWithText(startChat).assertIsDisplayed().getBoundsInRoot()
      val openBefore = onNodeWithText(open).assertIsDisplayed().getBoundsInRoot()
      onNodeWithText(CLOSING_LINE).assertIsNotDisplayed()
      assertTrue(startBefore.bottom <= ShortViewportHeight, "Start a chat must be inside viewport: $startBefore")
      assertTrue(openBefore.bottom <= ShortViewportHeight, "Open must be inside viewport: $openBefore")

      onNodeWithText(CLOSING_LINE).performScrollTo().assertIsDisplayed()

      val closingAfter = onNodeWithText(CLOSING_LINE).getBoundsInRoot()
      val nameAfter = onNodeWithText(NAME).getBoundsInRoot()
      val startAfter = onNodeWithText(startChat).assertIsDisplayed().getBoundsInRoot()
      val openAfter = onNodeWithText(open).assertIsDisplayed().getBoundsInRoot()

      assertTrue(
        nameAfter.top < nameBefore.top,
        "Header should scroll up with the description: $nameBefore -> $nameAfter",
      )
      assertTrue(
        closingAfter.bottom <= startAfter.top,
        "Closing line must scroll above pinned buttons: $closingAfter vs $startAfter",
      )
      assertEquals(startBefore.top, startAfter.top, "Start a chat must stay pinned while scrolling")
      assertEquals(openBefore.top, openAfter.top, "Open must stay pinned while scrolling")
    }

  private fun assertShortDescriptionKeepsCompactLayout(width: Dp) =
    runSkikoComposeUiTest(Size(width.value, TallViewportHeight.value), Density(1f)) {
      val startChat = getString(Res.string.start_chat)
      val open = getString(Res.string.open)
      showPreview(width, SHORT_DESCRIPTION)
      waitFor(hasText(SHORT_DESCRIPTION))

      val nameBounds = onNodeWithText(NAME).assertIsDisplayed().getBoundsInRoot()
      val descriptionBounds = onNodeWithText(SHORT_DESCRIPTION).assertIsDisplayed().getBoundsInRoot()
      val startBounds = onNodeWithText(startChat).assertIsDisplayed().getBoundsInRoot()
      val openBounds = onNodeWithText(open).assertIsDisplayed().getBoundsInRoot()

      val gap = startBounds.top - descriptionBounds.bottom
      assertTrue(
        gap in (SectionGap - GapTolerance)..(SectionGap + GapTolerance),
        "Short description should sit directly above actions with 16 dp gap, got $gap",
      )
      assertEquals(startBounds.top, openBounds.top, "Action buttons must share one row")
      val expectedHeight =
        ExpectedAvatarHeight + SectionGap + descriptionBounds.height + SectionGap + ExpectedButtonHeight
      val totalHeight = startBounds.bottom - nameBounds.top
      assertTrue(
        totalHeight in (expectedHeight - GapTolerance)..(expectedHeight + GapTolerance),
        "Short description sheet should match compact height $expectedHeight, got $totalHeight",
      )
    }

  @Test
  fun longDescriptionScrollsInBottomSheetWithPinnedActions() {
    assertLongDescriptionScrollsWithPinnedActions(PhoneWidth)
  }

  @Test
  fun longDescriptionScrollsInDialogWithPinnedActions() {
    assertLongDescriptionScrollsWithPinnedActions(TabletWidth)
  }

  @Test
  fun shortDescriptionKeepsCompactLayoutInBottomSheet() {
    assertShortDescriptionKeepsCompactLayout(PhoneWidth)
  }

  @Test
  fun shortDescriptionKeepsCompactLayoutInDialog() {
    assertShortDescriptionKeepsCompactLayout(TabletWidth)
  }
}
