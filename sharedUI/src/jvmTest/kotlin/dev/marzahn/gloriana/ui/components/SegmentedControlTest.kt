package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val PhoneColumn = 379.dp

@OptIn(ExperimentalTestApi::class)
class SegmentedControlTest {
  private val segments = (1..8).map { Segment(it, "Segment number $it") }
  private val kinds = listOf("Characters", "Personas", "Lorebooks", "Presets").map { Segment(it, it) }

  @Test
  fun aControlBelowTheFoldLeavesItsPageWhereItWasAndShowsItsChosenSegmentInItsOwnTrack() = runComposeUiTest {
    val page = ScrollState(0)
    setContent {
      GlorianaTheme(WidthClass.of(300.dp)) {
        Column(Modifier.size(300.dp, 400.dp).verticalScroll(page)) {
          Spacer(Modifier.height(1200.dp))
          SegmentedControl(segments, selected = 8, onSelect = {})
        }
      }
    }
    waitForIdle()

    assertEquals(0, page.value)
    assertTrue(trackScroll().value() > 0f)
  }

  @Test
  fun labelsThatFitSpreadTheTrackAcrossTheColumn() = runComposeUiTest {
    showFillingWhereItFits(kinds)

    val track = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).getBoundsInRoot()
    val column = onRoot().getBoundsInRoot()
    assertEquals(track.left - column.left, column.right - track.right)
    assertEquals(0f, trackScroll().maxValue())
  }

  @Test
  fun labelsThatDoNotFitStillScrollSideways() = runComposeUiTest {
    showFillingWhereItFits(segments)

    assertTrue(trackScroll().maxValue() > 0f)
  }

  @Test
  fun spreadWidthsFillTheLeastWidthAndKeepWiderLabelsWider() {
    assertEquals(listOf(25, 25, 25, 25), spreadWidths(listOf(10, 20, 15, 5), 100))
    assertEquals(listOf(70, 30), spreadWidths(listOf(60, 20), 100))
    assertEquals(listOf(33, 33, 34), spreadWidths(listOf(1, 1, 1), 100))
    assertEquals(listOf(80, 90), spreadWidths(listOf(80, 90), 100))
  }

  @Test
  fun switchingTabsShowsSelectedPillOnExactlyOneTabAndKeepsTrackColourEveryFrame() =
    runSkikoComposeUiTest(Size(400f, 120f), Density(1f)) {
      val tabs = listOf(Segment("a", "Trending 24 hours"), Segment("b", "Trending this week"))
      var selected by mutableStateOf("a")
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.of(400.dp)) {
          colors = GlorianaTheme.colors
          Box(Modifier.width(400.dp)) {
            SegmentedControl(tabs, selected = selected, onSelect = { selected = it }, width = SegmentWidth.Scrolling)
          }
        }
      }
      waitForIdle()

      fun pillSamplePoint(label: String): Pair<Int, Int> {
        val segment = onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
          .getBoundsInRoot()
        val text = onNodeWithText(label, useUnmergedTree = true).getBoundsInRoot()
        assertTrue(segment.left < text.left, "Expected pill padding outside text for $label")
        val x = ((segment.left.value + text.left.value) / 2f).roundToInt()
        val y = ((segment.top.value + segment.bottom.value) / 2f).roundToInt()
        return x to y
      }

      val track = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).getBoundsInRoot()
      val trackX = (track.left.value - 2f).roundToInt()
      val trackY = ((track.top.value + track.bottom.value) / 2f).roundToInt()
      val (firstX, firstY) = pillSamplePoint("Trending 24 hours")
      val (secondX, secondY) = pillSamplePoint("Trending this week")

      fun assertSinglePillAndSteadyTrack(step: String) {
        val pixels = onRoot().captureToImage().toPixelMap()
        val trackColor = pixels[trackX, trackY]
        assertTrue(
          trackColor.isCloseTo(colors.surface2),
          "$step: track colour changed from ${colors.surface2} to $trackColor",
        )
        val firstColor = pixels[firstX, firstY]
        val secondColor = pixels[secondX, secondY]
        val firstSelected = firstColor.isCloseTo(colors.raised)
        val secondSelected = secondColor.isCloseTo(colors.raised)
        assertTrue(
          firstSelected xor secondSelected,
          "$step: expected selected pill on exactly one tab, got first=$firstColor second=$secondColor",
        )
        val unselectedColor = if (firstSelected) secondColor else firstColor
        assertTrue(
          unselectedColor.isCloseTo(colors.surface2),
          "$step: unselected tab flashed $unselectedColor instead of track ${colors.surface2}",
        )
      }

      assertSinglePillAndSteadyTrack("initial")
      mainClock.autoAdvance = false
      onNodeWithText("Trending this week").performClick()
      repeat(20) { frame ->
        mainClock.advanceTimeByFrame()
        assertSinglePillAndSteadyTrack("to-second frame $frame")
      }
      onNodeWithText("Trending 24 hours").performClick()
      repeat(20) { frame ->
        mainClock.advanceTimeByFrame()
        assertSinglePillAndSteadyTrack("to-first frame $frame")
      }
    }

  private fun Color.isCloseTo(other: Color): Boolean =
    abs(red - other.red) < 0.04f &&
      abs(green - other.green) < 0.04f &&
      abs(blue - other.blue) < 0.04f &&
      abs(alpha - other.alpha) < 0.04f

  private fun <T> ComposeUiTest.showFillingWhereItFits(shown: List<Segment<T>>) {
    setContent {
      GlorianaTheme(WidthClass.of(PhoneColumn)) {
        Box(Modifier.width(PhoneColumn)) {
          SegmentedControl(shown, shown.first().value, {}, width = SegmentWidth.FillingWhereItFits)
        }
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.trackScroll() = checkNotNull(
    onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
      .fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange),
  )
}
