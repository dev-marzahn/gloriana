package dev.marzahn.gloriana.ui.setup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.ImportState
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.setup_bring_character
import dev.marzahn.gloriana.ui.resources.setup_bring_character_line
import dev.marzahn.gloriana.ui.resources.setup_choose_name
import dev.marzahn.gloriana.ui.resources.setup_connect_model
import dev.marzahn.gloriana.ui.resources.setup_start_chat
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class WelcomeStepsTest {
  private val welcomeState = SetupState.Shown(
    step = SetupStep.Welcome,
    library = SetupLibrary(connection = null, characters = emptyList(), personaName = "User"),
    imports = ImportState(),
    resumed = false,
    name = NameEntry(),
    picked = null,
  )
  private val actions = SetupFrameActions(onBack = {}, onSkipSetup = {}, onSkipStep = {})

  private fun assertBadgesTopAligned(width: Dp, expectedRow2Lines: Int) = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.of(width)) {
        Box(Modifier.size(width, 900.dp)) {
          WelcomeStep(welcomeState, onIntent = {}, actions = actions)
        }
      }
    }

    val row2Title = text(Res.string.setup_bring_character)
    val row2Line = text(Res.string.setup_bring_character_line)
    val lineLayouts = mutableListOf<TextLayoutResult>()
    onNodeWithText(row2Line, useUnmergedTree = true).fetchSemanticsNode()
      .config[SemanticsActions.GetTextLayoutResult].action?.invoke(lineLayouts)
    assertEquals(expectedRow2Lines, lineLayouts.single().lineCount, "width=$width row 2 body lines")

    val rows = listOf(
      "1" to text(Res.string.setup_connect_model),
      "2" to row2Title,
      "3" to text(Res.string.setup_choose_name),
      "4" to text(Res.string.setup_start_chat),
    )
    rows.forEach { (number, title) ->
      val badgeText = onNodeWithText(number, useUnmergedTree = true).getUnclippedBoundsInRoot()
      val titleBounds = onNodeWithText(title, useUnmergedTree = true).getUnclippedBoundsInRoot()
      val badgeCentre = (badgeText.top + badgeText.bottom) / 2
      val titleFirstLineCentre = titleBounds.top + with(density) { textLayoutOf(title).getLineBottom(0).toDp() } / 2
      assertTrue(
        abs((badgeCentre - titleFirstLineCentre).value) <= 1f,
        "width=$width row $number: badge centre $badgeCentre vs title first-line centre $titleFirstLineCentre",
      )
    }
  }

  @Test
  fun welcomeBadgesCentreOnTheTitleFirstLineAtBothWideAndNarrowCompactWidths() {
    assertBadgesTopAligned(420.dp, expectedRow2Lines = 1)
    assertBadgesTopAligned(240.dp, expectedRow2Lines = 2)
  }
}
