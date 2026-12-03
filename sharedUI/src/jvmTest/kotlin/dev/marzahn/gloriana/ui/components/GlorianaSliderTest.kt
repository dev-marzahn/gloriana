package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.testing.setProgress
import dev.marzahn.gloriana.ui.testing.sliderNamed
import dev.marzahn.gloriana.ui.testing.sliderShowing
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val NAME = "Temperature"
private const val TRACK = "track"

@OptIn(ExperimentalTestApi::class)
class GlorianaSliderTest {
  private var value by mutableStateOf<Double?>(null)
  private var width by mutableStateOf(320.dp)

  private fun ComposeUiTest.show(
    start: Double?,
    range: ClosedFloatingPointRange<Double> = 0.0..2.0,
    error: String? = null,
  ) {
    value = start
    val scale = SliderScale(range, SliderStep.Hundredth)
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaSlider(
          name = NAME,
          hint = "What it does",
          value = value,
          scale = scale,
          rangeText = "0 to 2",
          shown = { it.toString() },
          onChange = { value = it },
          modifier = Modifier.width(width),
          trackModifier = Modifier.testTag(TRACK),
          error = error,
        )
      }
    }
  }

  @Test
  fun anUnsetSliderReadsNotSentWithItsNameRangeAndHint() = runComposeUiTest {
    show(null)
    onNode(sliderShowing(NAME, "Not sent")).assertExists()
    val described = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("$NAME, 0 to 2"))
    onNode(sliderNamed(NAME) and described).assertExists()
    onNode(sliderNamed(NAME) and hasMergedText("What it does")).assertExists()
  }

  @Test
  fun keysStepIntoTheRangeAndBackToNotSent() = runComposeUiTest {
    show(null)
    track().requestFocus()
    track().performKeyInput { pressKey(Key.DirectionRight) }
    assertEquals(0.0, value)
    track().performKeyInput { pressKey(Key.DirectionRight) }
    assertEquals(0.01, value)
    track().performKeyInput { pressKey(Key.MoveEnd) }
    assertEquals(2.0, value)
    track().performKeyInput { pressKey(Key.PageDown) }
    assertEquals(1.8, value)
    track().performKeyInput { pressKey(Key.MoveHome) }
    assertNull(value)
  }

  @Test
  fun aTapOnTheStopUnsetsAndATapOnTheRangeSetsIt() = runComposeUiTest {
    show(1.0)
    track().performTouchInput { click(Offset(right, centerY)) }
    assertEquals(2.0, value)
    track().performTouchInput { click(Offset(10.dp.toPx(), centerY)) }
    assertNull(value)
  }

  @Test
  fun aDragEndingInTheGapUnsets() = runComposeUiTest {
    show(1.0)
    track().performTouchInput {
      down(center)
      moveTo(Offset(22.dp.toPx(), centerY))
      up()
    }
    assertNull(value)
  }

  @Test
  fun aDragAfterTheSliderWidensReadsTheNewWidth() = runComposeUiTest {
    show(null)
    track().dragAcross(to = 172.dp)
    assertEquals(1.0, value)
    width = 640.dp
    track().assertWidthIsEqualTo(640.dp)
    track().dragAcross(to = 332.dp)
    assertEquals(1.0, value)
  }

  @Test
  fun aDragKeepsGoingWhileItsValueRecomposesTheSlider() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaSlider(
          name = NAME,
          hint = null,
          value = value,
          scale = SliderScale(0.0..2.0, SliderStep.Hundredth),
          rangeText = "0 to 2",
          shown = { it.toString() },
          onChange = { value = it },
          modifier = Modifier.width(320.dp),
          trackModifier = Modifier.testTag(TRACK),
        )
      }
    }
    track().performTouchInput {
      down(Offset(100.dp.toPx(), centerY))
      moveTo(Offset(140.dp.toPx(), centerY))
      moveTo(Offset(172.dp.toPx(), centerY))
      up()
    }
    assertEquals(1.0, value)
  }

  @Test
  fun anOutOfRangeValueSaysSoAndShowsTheError() = runComposeUiTest {
    show(1.5, range = 0.0..1.0, error = "1.5 is outside the range")
    onNode(sliderShowing(NAME, "1.5, out of range")).assertExists()
    onNode(sliderNamed(NAME) and SemanticsMatcher.expectValue(SemanticsProperties.Error, "1.5 is outside the range"))
      .assertExists()
  }

  @Test
  fun accessibilityProgressBelowTheRangeUnsets() = runComposeUiTest {
    show(0.4)
    onNode(sliderNamed(NAME)).setProgress(1.25f)
    assertEquals(1.25, value)
    onNode(sliderNamed(NAME)).setProgress(-1f)
    assertNull(value)
  }

  @Test
  fun theTrackDraws40dpTallAndATouchJustOutsideStillLands() = runComposeUiTest {
    show(null)
    track().assertHeightIsEqualTo(40.dp)
    track().performTouchInput { click(Offset(right, bottom + 3.dp.toPx())) }
    assertEquals(2.0, value)
  }

  private fun ComposeUiTest.track() = onNodeWithTag(TRACK, useUnmergedTree = true)

  private fun SemanticsNodeInteraction.dragAcross(to: Dp) = performTouchInput {
    down(Offset(100.dp.toPx(), centerY))
    moveTo(Offset(to.toPx(), centerY))
    up()
  }

  private fun hasMergedText(text: String) = SemanticsMatcher("merged text $text") { node ->
    node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.any { it.text == text }
  }
}
