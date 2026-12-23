package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertTrue

private val PhoneColumn = 344.dp
private val FillProbe = 2.dp
private val ReachPastChip = 20.dp

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ChipFieldTest {
  private fun ComposeUiTest.showChips(chips: List<String>) {
    setContent {
      var shown by remember { mutableStateOf(chips) }
      GlorianaTheme(WidthClass.of(PhoneColumn)) {
        Box(Modifier.width(PhoneColumn)) {
          ChipField(ChipFieldText("Keys", "Add a key", hint = null), shown, { change -> shown = change(shown) })
        }
      }
    }
  }

  private fun ComposeUiTest.tapAwayFromRemove(chip: String, away: Dp) {
    val remove = onNode(hasContentDescription("Remove $chip")).getBoundsInRoot()
    val tap = with(density) {
      Offset(((remove.left + remove.right) / 2).toPx(), ((remove.top + remove.bottom) / 2 + away).toPx())
    }
    onRoot().performTouchInput { click(tap) }
    waitForIdle()
  }

  private fun ComposeUiTest.assertRemovedByATapAwayFromItsIcon(chips: List<String>, chip: String, away: Dp) {
    showChips(chips)

    tapAwayFromRemove(chip, away)

    onNode(hasContentDescription("Remove $chip")).assertDoesNotExist()
    (chips - chip).forEach { onNode(hasContentDescription("Remove $it")).assertExists() }
  }

  private fun ComposeUiTest.assertRemoveTargetFitsAFinger(chip: String) {
    val bounds = onNode(hasContentDescription("Remove $chip")).getBoundsInRoot()
    assertTarget(chip, "tall", bounds.height)
    assertTarget(chip, "wide", bounds.width)
  }

  private fun assertTarget(chip: String, side: String, size: Dp) {
    assertTrue(size >= PlatformMinimumTouchTarget, "Remove $chip is $size $side, under $PlatformMinimumTouchTarget")
  }

  @Test
  fun aLoneChipsRemoveTargetFitsAFinger() = runComposeUiTest {
    showChips(listOf("harbour"))

    assertRemoveTargetFitsAFinger("harbour")
  }

  @Test
  fun everyRemoveTargetInASharedRowFitsAFinger() = runComposeUiTest {
    val chips = listOf("pier", "gull")
    showChips(chips)

    chips.forEach { assertRemoveTargetFitsAFinger(it) }
  }

  @Test
  fun aTapAboveTheDrawnChipWithinItsTargetRemovesIt() = runComposeUiTest {
    assertRemovedByATapAwayFromItsIcon(listOf("harbour"), "harbour", -ReachPastChip)
  }

  @Test
  fun aTapBelowTheDrawnChipWithinItsTargetRemovesIt() = runComposeUiTest {
    assertRemovedByATapAwayFromItsIcon(listOf("harbour"), "harbour", ReachPastChip)
  }

  @Test
  fun aTapPastAChipInASharedRowRemovesOnlyThatChip() = runComposeUiTest {
    assertRemovedByATapAwayFromItsIcon(listOf("pier", "gull"), "gull", -ReachPastChip)
  }

  @Test
  fun aChipIsDrawnAtItsOwnHeightWhileItsRemoveTargetReachesPastIt() = runComposeUiTest {
    showChips(listOf("harbour"))

    val label = onNode(hasText("harbour")).getBoundsInRoot()
    val pixels = onRoot().captureToImage().toPixelMap()
    val x = with(density) { (label.right + FillProbe).roundToPx() }
    val middle = with(density) { ((label.top + label.bottom) / 2).roundToPx() }
    val fill = (0 until pixels.height).filter { y -> pixels[x, y] == LightLookColors.surface2 }
    val drawn = with(density) { (fill.last() - fill.first() + 1).toDp() }
    val remove = onNode(hasContentDescription("Remove harbour")).getBoundsInRoot()

    assertTrue(middle in fill)
    assertTrue(drawn < remove.height, "the chip draws $drawn tall, as tall as its remove target $remove")
  }
}
