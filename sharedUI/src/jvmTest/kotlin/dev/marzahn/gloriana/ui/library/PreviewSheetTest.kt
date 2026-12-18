package dev.marzahn.gloriana.ui.library

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.waitFor
import dev.marzahn.gloriana.ui.components.SheetPhoneViewportHeight
import dev.marzahn.gloriana.ui.components.SheetPhoneWidth
import dev.marzahn.gloriana.ui.components.assertExpandedIn
import dev.marzahn.gloriana.ui.components.assertPartialIn
import dev.marzahn.gloriana.ui.components.collapseByDrag
import dev.marzahn.gloriana.ui.components.dismissByDrag
import dev.marzahn.gloriana.ui.components.expandByDrag
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.open
import dev.marzahn.gloriana.ui.resources.start_chat
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getString
import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val NAME = "Tamsin"
private const val LONG_NAME =
  "Tamsin of the Outer Breakwater and the Northern Lighthouse Guild"
private const val CREATOR = "Wren"
private const val LONG_CREATOR = "Wren of the Harbour Cartographers Collective"
private const val VERSION = "2.1"
private const val LONG_VERSION = "2026.12-extended-harbour-edition"
private const val SHORT_DESCRIPTION = "Harbour pilot."
private const val OPENING_LINE = "Opening line of the long harbour chronicle."
private const val CLOSING_LINE = "Final line at the very end of the chronicle."
private const val DETAILS_SUMMARY = "More notes"
private const val DETAILS_CLOSING_LINE = "Hidden harbour chart revealed inside details."
private const val SHEET_BODY_TAG = "preview-sheet-body"
private const val MIDDLE_PARAGRAPHS = 24
private val TabletWidth = 700.dp
private val ShortViewportHeight = 640.dp
private val TallViewportHeight = 900.dp
private val GapTolerance = 2.dp
private val SectionGap = 16.dp
private val ExpectedAvatarWidth = 72.dp
private val ExpectedAvatarHeight = 96.dp
private val ExpectedButtonHeight = 48.dp
private val AvatarMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image)

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PreviewSheetTest {
  private val tempDir = Files.createTempDirectory("preview-sheet-avatar")
  private val avatarPath = tempDir.resolve("preview.png").also {
    ImageIO.write(BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", it.toFile())
  }.toString()

  @AfterTest
  fun cleanUp() {
    tempDir.toFile().deleteRecursively()
  }
  private fun longDescription(): String = buildList {
    add(OPENING_LINE)
    repeat(MIDDLE_PARAGRAPHS) { index ->
      add("Paragraph ${index + 1}: Tamsin keeps the lantern lit along the outer breakwater through every storm.")
    }
    add(CLOSING_LINE)
  }.joinToString("\n\n")

  private fun preview(
    description: String,
    name: String = NAME,
    creator: String = CREATOR,
    version: String = VERSION,
    avatarPath: String? = null,
  ): CharacterPreview = CharacterPreview(
    id = Uuid.random(),
    name = name,
    creator = creator,
    version = version,
    description = description,
    avatarPath = avatarPath,
  )

  private fun ComposeUiTest.showPreview(
    width: Dp,
    preview: CharacterPreview,
    modifier: Modifier = Modifier,
    onAvatar: () -> Unit = {},
    onDismiss: () -> Unit = {},
  ) {
    setContent {
      GlorianaTheme(widthClass = WidthClass.of(width)) {
        PreviewSheet(
          preview = preview,
          onOpen = {},
          onAvatar = onAvatar,
          onDismiss = onDismiss,
          modifier = modifier,
        )
      }
    }
  }

  private fun ComposeUiTest.assertHeaderCentred(name: String, creator: String, expectTextTaller: Boolean) {
    waitFor(AvatarMatcher)
    val avatarBounds = onNode(AvatarMatcher).assertIsDisplayed().getBoundsInRoot()
    val nameBounds = onNodeWithText(name).assertIsDisplayed().getBoundsInRoot()
    val metaBounds = onNodeWithText(creator, substring = true).assertIsDisplayed().getBoundsInRoot()
    val descriptionBounds = onNodeWithText(SHORT_DESCRIPTION).assertIsDisplayed().getBoundsInRoot()

    val textHeight = metaBounds.bottom - nameBounds.top
    if (expectTextTaller) {
      assertTrue(
        textHeight > avatarBounds.height,
        "Expected long name and meta ($textHeight) taller than avatar (${avatarBounds.height})",
      )
    } else {
      assertTrue(textHeight < avatarBounds.height, "Expected short text ($textHeight) shorter than avatar")
    }
    val avatarCenterY = (avatarBounds.top + avatarBounds.bottom) / 2
    val textCenterY = (nameBounds.top + metaBounds.bottom) / 2
    val centerDelta = abs((avatarCenterY - textCenterY).value).dp
    assertTrue(
      centerDelta <= GapTolerance,
      "Avatar ($avatarCenterY) and text ($textCenterY) should be vertically centred, delta $centerDelta",
    )
    val rowBottom = if (expectTextTaller) metaBounds.bottom else avatarBounds.bottom
    val descriptionGap = descriptionBounds.top - rowBottom
    assertTrue(
      descriptionGap in (SectionGap - GapTolerance)..(SectionGap + GapTolerance),
      "Description should start 16 dp below header row, got $descriptionGap",
    )
  }

  private fun assertShortDescriptionKeepsCompactLayout(width: Dp) =
    runSkikoComposeUiTest(Size(width.value, TallViewportHeight.value), Density(1f)) {
      val startChat = getString(Res.string.start_chat)
      val open = getString(Res.string.open)
      var dismissed = false
      showPreview(width, preview(SHORT_DESCRIPTION, avatarPath = avatarPath), onDismiss = { dismissed = true })
      waitFor(hasText(SHORT_DESCRIPTION))
      waitFor(AvatarMatcher)

      val avatarBounds = onNode(AvatarMatcher).assertIsDisplayed().getBoundsInRoot()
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
      val totalHeight = startBounds.bottom - avatarBounds.top
      assertTrue(
        totalHeight in (expectedHeight - GapTolerance)..(expectedHeight + GapTolerance),
        "Short description sheet should match compact height $expectedHeight, got $totalHeight",
      )
      if (width == SheetPhoneWidth) {
        dismissByDrag(onNodeWithText(NAME), TallViewportHeight)
        assertTrue(dismissed, "Short description sheet should dismiss directly with no partial stop")
      }
    }

  @Test
  fun previewAvatarIs72By96AndTappable() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, TallViewportHeight.value), Density(1f)) {
      var opened = false
      showPreview(SheetPhoneWidth, preview(SHORT_DESCRIPTION, avatarPath = avatarPath), onAvatar = { opened = true })
      waitFor(hasText(SHORT_DESCRIPTION))
      waitFor(AvatarMatcher)

      val avatarNode = onNode(AvatarMatcher).assertIsDisplayed()
      val bounds = avatarNode.getBoundsInRoot()
      assertTrue(
        bounds.width in (ExpectedAvatarWidth - GapTolerance)..(ExpectedAvatarWidth + GapTolerance),
        "Preview avatar width should be $ExpectedAvatarWidth, got ${bounds.width}",
      )
      assertTrue(
        bounds.height in (ExpectedAvatarHeight - GapTolerance)..(ExpectedAvatarHeight + GapTolerance),
        "Preview avatar height should be $ExpectedAvatarHeight, got ${bounds.height}",
      )

      avatarNode.performClick()
      assertTrue(opened, "Tapping the preview avatar should open full screen")
    }

  @Test
  fun letterAvatarIsNotTappable() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, TallViewportHeight.value), Density(1f)) {
      showPreview(SheetPhoneWidth, preview(SHORT_DESCRIPTION, avatarPath = null))
      waitFor(hasText(SHORT_DESCRIPTION))

      onNode(AvatarMatcher).assertDoesNotExist()
    }

  @Test
  fun avatarAndTextCenterVerticallyWhenAvatarIsTaller() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, TallViewportHeight.value), Density(1f)) {
      showPreview(SheetPhoneWidth, preview(SHORT_DESCRIPTION, avatarPath = avatarPath))
      waitFor(hasText(SHORT_DESCRIPTION))

      assertHeaderCentred(NAME, CREATOR, expectTextTaller = false)
    }

  @Test
  fun avatarAndTextCenterVerticallyWhenTextBlockIsTaller() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, TallViewportHeight.value), Density(1f)) {
      val item = preview(
        SHORT_DESCRIPTION,
        name = LONG_NAME,
        creator = LONG_CREATOR,
        version = LONG_VERSION,
        avatarPath = avatarPath,
      )
      showPreview(SheetPhoneWidth, item)
      waitFor(hasText(SHORT_DESCRIPTION))

      assertHeaderCentred(LONG_NAME, LONG_CREATOR, expectTextTaller = true)
    }

  @Test
  fun longDescriptionOpensPartiallyExpandedAndExpandsOnDragUp() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      val startChat = getString(Res.string.start_chat)
      val open = getString(Res.string.open)
      showPreview(SheetPhoneWidth, preview(longDescription()))
      waitFor(hasText(OPENING_LINE))

      onNodeWithText(NAME).assertPartialIn(SheetPhoneViewportHeight)
      val startPartial = onNodeWithText(startChat).assertIsDisplayed().getBoundsInRoot()
      val openPartial = onNodeWithText(open).assertIsDisplayed().getBoundsInRoot()
      onNodeWithText(OPENING_LINE).assertIsDisplayed()
      onNodeWithText(CLOSING_LINE).assertIsNotDisplayed()
      assertTrue(
        startPartial.bottom <= SheetPhoneViewportHeight,
        "Start a chat must stay visible while partial: $startPartial",
      )
      assertTrue(openPartial.bottom <= SheetPhoneViewportHeight, "Open must stay visible while partial: $openPartial")

      expandByDrag(onNodeWithText(NAME), SheetPhoneViewportHeight)

      onNodeWithText(NAME).assertExpandedIn(SheetPhoneViewportHeight)
      val startExpanded = onNodeWithText(startChat).assertIsDisplayed().getBoundsInRoot()
      val openExpanded = onNodeWithText(open).assertIsDisplayed().getBoundsInRoot()
      assertEquals(startPartial.top, startExpanded.top, "Start a chat must stay pinned while expanding")
      assertEquals(openPartial.top, openExpanded.top, "Open must stay pinned while expanding")

      onNodeWithText(CLOSING_LINE).performScrollTo().assertIsDisplayed()
      val closingAfter = onNodeWithText(CLOSING_LINE).getBoundsInRoot()
      val startAfter = onNodeWithText(startChat).assertIsDisplayed().getBoundsInRoot()
      assertTrue(
        closingAfter.bottom <= startAfter.top,
        "Closing line must scroll above pinned buttons: $closingAfter vs $startAfter",
      )
      assertEquals(startExpanded.top, startAfter.top, "Start a chat must stay pinned while scrolling")
    }

  @Test
  fun longDescriptionExpandsOnScrollingDescription() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      val startChat = getString(Res.string.start_chat)
      showPreview(SheetPhoneWidth, preview(longDescription()))
      waitFor(hasText(OPENING_LINE))

      onNodeWithText(NAME).assertPartialIn(SheetPhoneViewportHeight)
      val startPartial = onNodeWithText(startChat).assertIsDisplayed().getBoundsInRoot()

      expandByDrag(onNodeWithText(OPENING_LINE), SheetPhoneViewportHeight)

      onNodeWithText(NAME).assertExpandedIn(SheetPhoneViewportHeight)
      val startExpanded = onNodeWithText(startChat).assertIsDisplayed().getBoundsInRoot()
      assertEquals(startPartial.top, startExpanded.top, "Start a chat must stay pinned while expanding")
    }

  @Test
  fun longDescriptionCollapsesThenDismissesOnDragDown() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      var dismissed = false
      showPreview(SheetPhoneWidth, preview(longDescription()), onDismiss = { dismissed = true })
      waitFor(hasText(OPENING_LINE))

      expandByDrag(onNodeWithText(NAME), SheetPhoneViewportHeight)
      onNodeWithText(NAME).assertExpandedIn(SheetPhoneViewportHeight)

      collapseByDrag(onNodeWithText(NAME), SheetPhoneViewportHeight)
      onNodeWithText(NAME).assertPartialIn(SheetPhoneViewportHeight)
      assertFalse(dismissed, "Collapsing to partial must not dismiss")

      dismissByDrag(onNodeWithText(NAME), SheetPhoneViewportHeight)
      assertTrue(dismissed, "Second drag down should dismiss")
    }

  @Test
  fun openingDetailsWhilePartiallyExpandedUpdatesSheetHeightImmediately() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      val startChat = getString(Res.string.start_chat)
      val open = getString(Res.string.open)
      val detailsBody = buildList {
        repeat(14) { index ->
          add("Detail entry ${index + 1}: Tide tables and channel markers for the outer shoals.")
        }
        add(DETAILS_CLOSING_LINE)
      }.joinToString("\n\n")
      val description = buildString {
        append("<details><summary>")
        append(DETAILS_SUMMARY)
        append("</summary>\n\n")
        append(detailsBody)
        append("\n\n</details>\n\n")
        repeat(4) { index ->
          append("Note ${index + 1}: Tamsin guides vessels past the breakwater in every tide.\n\n")
        }
      }
      showPreview(SheetPhoneWidth, preview(description), modifier = Modifier.testTag(SHEET_BODY_TAG))
      waitFor(hasText(DETAILS_SUMMARY))

      onNodeWithText(NAME).assertPartialIn(SheetPhoneViewportHeight)
      val startBefore = onNodeWithText(startChat).assertIsDisplayed().getBoundsInRoot()
      val openBefore = onNodeWithText(open).assertIsDisplayed().getBoundsInRoot()
      val heightBefore = onNodeWithTag(SHEET_BODY_TAG).getBoundsInRoot().height
      assertTrue(
        heightBefore < SheetPhoneViewportHeight - 100.dp,
        "Initial sheet height should be between half and full viewport, got $heightBefore",
      )

      onNodeWithText(DETAILS_SUMMARY).performClick()
      waitForIdle()

      val heightAfter = onNodeWithTag(SHEET_BODY_TAG).getBoundsInRoot().height
      assertTrue(
        heightAfter > heightBefore + 80.dp,
        "Opening Details while partial must grow sheet height immediately: $heightBefore -> $heightAfter",
      )
      val startAfterDetails = onNodeWithText(startChat).assertIsDisplayed().getBoundsInRoot()
      val openAfterDetails = onNodeWithText(open).assertIsDisplayed().getBoundsInRoot()
      assertTrue(
        startAfterDetails.bottom <= SheetPhoneViewportHeight,
        "Start a chat must stay within viewport after Details opens: $startAfterDetails",
      )
      assertTrue(
        openAfterDetails.bottom <= SheetPhoneViewportHeight,
        "Open must stay within viewport after Details opens: $openAfterDetails",
      )
      assertEquals(startBefore.top, startAfterDetails.top, "Start a chat must stay pinned after Details opens")
      assertEquals(openBefore.top, openAfterDetails.top, "Open must stay pinned after Details opens")
      onNodeWithText(DETAILS_CLOSING_LINE).assertIsNotDisplayed()

      expandByDrag(onNodeWithText(NAME), SheetPhoneViewportHeight)
      onNodeWithText(DETAILS_CLOSING_LINE).performScrollTo().assertIsDisplayed()
    }

  @Test
  fun longDescriptionScrollsInDialogWithPinnedActions() =
    runSkikoComposeUiTest(Size(TabletWidth.value, ShortViewportHeight.value), Density(1f)) {
      val startChat = getString(Res.string.start_chat)
      val open = getString(Res.string.open)
      showPreview(TabletWidth, preview(longDescription()))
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

  @Test
  fun shortDescriptionKeepsCompactLayoutInBottomSheet() {
    assertShortDescriptionKeepsCompactLayout(SheetPhoneWidth)
  }

  @Test
  fun shortDescriptionKeepsCompactLayoutInDialog() {
    assertShortDescriptionKeepsCompactLayout(TabletWidth)
  }
}
