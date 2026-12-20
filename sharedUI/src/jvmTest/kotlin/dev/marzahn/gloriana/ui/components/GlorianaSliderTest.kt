package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.setProgress
import dev.marzahn.gloriana.ui.testing.sliderNamed
import dev.marzahn.gloriana.ui.testing.sliderShowing
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NAME = "Temperature"
private const val TRACK = "track"
private const val COLOR_TOLERANCE = 0.03f

@OptIn(ExperimentalTestApi::class)
@HeavyUi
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
    onNodeWithContentDescription("Unset $NAME").assertDoesNotExist()
  }

  @Test
  fun keysStepIntoTheRangeAndDeleteOrBackspaceUnsets() = runComposeUiTest {
    show(null)
    track().requestFocus()
    track().performKeyInput { pressKey(Key.DirectionLeft) }
    assertEquals(0.0, value)
    track().performKeyInput { pressKey(Key.DirectionRight) }
    assertEquals(0.01, value)
    track().performKeyInput { pressKey(Key.MoveEnd) }
    assertEquals(2.0, value)
    track().performKeyInput { pressKey(Key.PageDown) }
    assertEquals(1.8, value)
    track().performKeyInput { pressKey(Key.MoveHome) }
    assertEquals(0.0, value)
    track().performKeyInput { pressKey(Key.Delete) }
    assertNull(value)
    track().performKeyInput { pressKey(Key.MoveHome) }
    assertEquals(0.0, value)
    track().performKeyInput { pressKey(Key.Backspace) }
    assertNull(value)
  }

  @Test
  fun tappingEitherEndOfTheTrackSetsTheRangeBounds() = runComposeUiTest {
    show(1.0)
    track().performTouchInput { click(Offset(right, centerY)) }
    assertEquals(2.0, value)
    track().performTouchInput { click(Offset(left, centerY)) }
    assertEquals(0.0, value)
  }

  @Test
  fun unsetButtonClearsValueFocusesTrackAndKeepsBoxEndFixed() = runComposeUiTest {
    show(null)
    val notSentBox = onNodeWithTag(SLIDER_VALUE_BOX_TAG, useUnmergedTree = true).getBoundsInRoot()
    track().performTouchInput { click(Offset(centerX, centerY)) }
    assertEquals(1.0, value)
    val setBox = onNodeWithTag(SLIDER_VALUE_BOX_TAG, useUnmergedTree = true).getBoundsInRoot()
    assertEquals(notSentBox.right, setBox.right)
    assertEquals(notSentBox.left, setBox.left)
    onNodeWithContentDescription("Unset $NAME").performClick()
    assertNull(value)
    track().assertIsFocused()
    onNodeWithContentDescription("Unset $NAME").assertDoesNotExist()
  }

  @Test
  fun aDragAfterTheSliderWidensReadsTheNewWidth() = runComposeUiTest {
    show(null)
    track().dragAcross(to = 160.dp)
    assertEquals(1.0, value)
    width = 640.dp
    track().assertWidthIsEqualTo(640.dp)
    track().dragAcross(to = 320.dp)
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
      moveTo(Offset(130.dp.toPx(), centerY))
      moveTo(Offset(160.dp.toPx(), centerY))
      up()
    }
    assertEquals(1.0, value)
  }

  @Test
  fun anOutOfRangeValueSaysSoShowsErrorAndCanBeUnset() = runComposeUiTest {
    show(1.5, range = 0.0..1.0, error = "1.5 is outside the range")
    onNode(sliderShowing(NAME, "1.5, out of range")).assertExists()
    onNode(sliderNamed(NAME) and SemanticsMatcher.expectValue(SemanticsProperties.Error, "1.5 is outside the range"))
      .assertExists()
    onNodeWithContentDescription("Unset $NAME").performClick()
    assertNull(value)
  }

  @Test
  fun accessibilityCustomActionUnsetsWhenSetAndHidesWhenNotSent() = runComposeUiTest {
    show(0.4)
    onNode(sliderNamed(NAME)).setProgress(1.25f)
    assertEquals(1.25, value)
    val actions = onNode(sliderNamed(NAME)).fetchSemanticsNode().config[SemanticsActions.CustomActions]
    val unset = actions.single { it.label == "Unset" }
    assertTrue(unset.action())
    waitForIdle()
    assertNull(value)
    assertTrue(SemanticsActions.CustomActions !in onNode(sliderNamed(NAME)).fetchSemanticsNode().config)
  }

  @Test
  fun theTrackDraws40dpTallAndATouchJustOutsideStillLands() = runComposeUiTest {
    show(null)
    track().assertHeightIsEqualTo(40.dp)
    track().performTouchInput { click(Offset(right, bottom + 3.dp.toPx())) }
    assertEquals(2.0, value)
  }

  @Test
  fun focusedTrackDrawsFocusRingInAccentWhenNotSentAndWhenThumbShows() = runComposeUiTest {
    var accent = Color.Unspecified
    lateinit var focusManager: FocusManager
    value = null
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        accent = GlorianaTheme.colors.accent
        focusManager = LocalFocusManager.current
        GlorianaSlider(
          name = NAME,
          hint = null,
          value = value,
          scale = SliderScale(0.0..1.0, SliderStep.Hundredth),
          rangeText = "0 to 1",
          shown = { it.toString() },
          onChange = { value = it },
          modifier = Modifier.width(320.dp),
          trackModifier = Modifier.testTag(TRACK),
        )
      }
    }
    val unfocusedNotSent = track().captureToImage().toPixelMap()
    track().requestFocus()
    waitForIdle()
    val focusedNotSent = track().captureToImage().toPixelMap()
    assertTrue(
      hasAddedColor(before = unfocusedNotSent, after = focusedNotSent, target = accent),
      "Not sent focus ring should be drawn in accent",
    )

    runOnIdle { focusManager.clearFocus() }
    value = 0.5
    waitForIdle()
    val unfocusedSet = track().captureToImage().toPixelMap()
    track().requestFocus()
    waitForIdle()
    val focusedSet = track().captureToImage().toPixelMap()
    assertTrue(
      hasAddedColor(before = unfocusedSet, after = focusedSet, target = accent),
      "Thumb focus ring should be drawn in accent",
    )
  }

  @Test
  fun unsetButtonShowsOneTooltipOnHover() = runComposeUiTest {
    show(1.0)
    val label = "Unset $NAME"
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick), useUnmergedTree = true).assertCountEquals(1)
    onNodeWithContentDescription(label).performMouseInput { enter(center) }
    mainClock.advanceTimeBy(1500)
    onAllNodesWithText(label).assertCountEquals(1)
  }

  private fun hasAddedColor(before: PixelMap, after: PixelMap, target: Color): Boolean {
    for (y in 0 until after.height) {
      for (x in 0 until after.width) {
        if (after[x, y].matches(target) && !before[x, y].matches(target)) return true
      }
    }
    return false
  }

  private fun Color.matches(target: Color): Boolean =
    abs(red - target.red) < COLOR_TOLERANCE &&
      abs(green - target.green) < COLOR_TOLERANCE &&
      abs(blue - target.blue) < COLOR_TOLERANCE &&
      abs(alpha - target.alpha) < COLOR_TOLERANCE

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
