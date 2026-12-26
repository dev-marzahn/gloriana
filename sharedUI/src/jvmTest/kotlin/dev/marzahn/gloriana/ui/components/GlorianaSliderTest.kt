package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalViewConfiguration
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.COLOR_TOLERANCE
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.testing.setProgress
import dev.marzahn.gloriana.ui.testing.sliderNamed
import dev.marzahn.gloriana.ui.testing.sliderShowing
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NAME = "Temperature"
private const val TRACK = "track"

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
  fun anUnsetSliderShowsEmDashInValueBoxAndNotSentBetweenBounds() = runComposeUiTest {
    show(null)
    val valueBox = onNodeWithTag(SLIDER_VALUE_BOX_TAG, useUnmergedTree = true)
    valueBox.assertExists()
    onNodeWithText("—", useUnmergedTree = true).assertExists()
    val minBounds = onNodeWithText("0.0", useUnmergedTree = true).getBoundsInRoot()
    val maxBounds = onNodeWithText("2.0", useUnmergedTree = true).getBoundsInRoot()
    val noteBounds = onNodeWithText("Not sent", useUnmergedTree = true).getBoundsInRoot()
    assertTrue(noteBounds.left > minBounds.right, "Not sent note should sit after min bound")
    assertTrue(noteBounds.right < maxBounds.left, "Not sent note should sit before max bound")
  }

  @Test
  fun aVerticalSwipeOverTheTrackLeavesTheValueUnchangedAndUnconsumed() =
    assertTheSliderIgnoresASwipe { touchSlop -> listOf(Offset(2f, 2f * touchSlop), Offset(2f, 2f * touchSlop)) }

  @Test
  fun aSteepDiagonalSwipeOverTheTrackLeavesTheValueUnchangedAndUnconsumed() =
    assertTheSliderIgnoresASwipe { touchSlop -> listOf(Offset(1.2f * touchSlop, 4f * touchSlop)) }

  @Test
  fun aVerticalSwipeThatTurnsSidewaysStillLeavesTheValueUnchangedAndUnconsumed() =
    assertTheSliderIgnoresASwipe { touchSlop -> listOf(Offset(0f, 2f * touchSlop), Offset(5f * touchSlop, 0f)) }

  private fun assertTheSliderIgnoresASwipe(moves: (touchSlop: Float) -> List<Offset>) = runComposeUiTest {
    var touchSlop = 0f
    var sawUnconsumedVerticalMove = false
    var anyConsumed = false
    value = null
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        touchSlop = LocalViewConfiguration.current.touchSlop
        Box(
          Modifier.pointerInput(Unit) {
            awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false)
              while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                event.changes.forEach { change ->
                  if (change.isConsumed) anyConsumed = true
                  if (change.positionChange().y != 0f && !change.isConsumed) {
                    sawUnconsumedVerticalMove = true
                  }
                }
                if (event.changes.none { it.pressed }) break
              }
            }
          },
        ) {
          GlorianaSlider(
            name = NAME,
            hint = "What it does",
            value = value,
            scale = SliderScale(0.0..2.0, SliderStep.Hundredth),
            rangeText = "0 to 2",
            shown = { it.toString() },
            onChange = { value = it },
            modifier = Modifier.width(width),
            trackModifier = Modifier.testTag(TRACK),
          )
        }
      }
    }
    track().performTouchInput {
      down(Offset(centerX, centerY))
      moves(touchSlop).forEach { moveBy(it) }
      up()
    }
    waitForIdle()
    assertNull(value)
    assertTrue(sawUnconsumedVerticalMove, "parent should receive the vertical move unconsumed")
    assertFalse(anyConsumed, "vertical swipe should not be consumed by the slider")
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
    track().assertWidthIsEqualTo(width)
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
  fun theTrackDrawsAtTouchHeightIgnoresTapsOutsideAndAcceptsTapsBelowTheGroove() = runComposeUiTest {
    show(null)
    track().assertHeightIsEqualTo(ElizabethTokens.targetTouch)
    onNodeWithText("0.0", useUnmergedTree = true).assertExists()
    onNodeWithText("2.0", useUnmergedTree = true).assertExists()
    track().performTouchInput { click(Offset(right, bottom + 3.dp.toPx())) }
    assertNull(value)
    track().performTouchInput { click(Offset(right, bottom - 1.dp.toPx())) }
    assertEquals(2.0, value)
  }

  @Test
  fun pressingNarrowsTheHandleShowsTheIndicatorFollowingDragAndRestoresOnRelease() = runComposeUiTest {
    var accent = Color.Unspecified
    value = 1.0
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        accent = GlorianaTheme.colors.accent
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
    waitForIdle()
    val restHandleWidth = handleBarWidthPx(track().captureToImage().toPixelMap(), accent)
    assertTrue(restHandleWidth >= 3, "expected resting handle width >= 3px, was $restHandleWidth")

    track().performTouchInput { down(Offset(centerX, centerY)) }
    waitForIdle()
    val pressedHandleWidth = handleBarWidthPx(track().captureToImage().toPixelMap(), accent)
    assertTrue(
      pressedHandleWidth < restHandleWidth,
      "pressing should narrow the handle (rest=$restHandleWidth, pressed=$pressedHandleWidth)",
    )
    val initialBubble = onNodeWithTag(SLIDER_VALUE_INDICATOR_TAG)
    initialBubble.assertExists()
    val initialLeft = initialBubble.getBoundsInRoot().left

    track().performTouchInput { moveTo(Offset(centerX + 80.dp.toPx(), centerY)) }
    waitForIdle()
    val movedLeft = onNodeWithTag(SLIDER_VALUE_INDICATOR_TAG).getBoundsInRoot().left
    assertTrue(movedLeft > initialLeft, "value indicator should follow drag ($initialLeft -> $movedLeft)")

    mainClock.autoAdvance = false
    track().performTouchInput { up() }
    mainClock.advanceTimeByFrame()
    val midReleaseWidth = handleBarWidthPx(track().captureToImage().toPixelMap(), accent)
    assertTrue(
      midReleaseWidth < restHandleWidth,
      "handle should animate on release rather than snapping immediately (mid=$midReleaseWidth, rest=$restHandleWidth)",
    )

    mainClock.autoAdvance = true
    waitForIdle()
    val restoredHandleWidth = handleBarWidthPx(track().captureToImage().toPixelMap(), accent)
    assertTrue(
      restoredHandleWidth > pressedHandleWidth,
      "releasing should restore the handle width (pressed=$pressedHandleWidth, restored=$restoredHandleWidth)",
    )
    onNodeWithTag(SLIDER_VALUE_INDICATOR_TAG).assertDoesNotExist()
  }

  private fun handleBarWidthPx(pixels: PixelMap, accent: Color): Int {
    val y = pixels.height / 4
    var count = 0
    for (x in 0 until pixels.width) {
      if (pixels[x, y].matches(accent)) count++
    }
    return count
  }

  @Test
  fun aValuePastEitherEndDrawsTheTrackAndHandleAsAtThatEnd() = runComposeUiTest {
    show(1.0, range = 0.0..1.0)
    val atTop = trackPixels()
    value = 1.5
    assertContentEquals(atTop, trackPixels())
    value = 0.0
    val atStart = trackPixels()
    value = -0.5
    assertContentEquals(atStart, trackPixels())
  }

  private fun ComposeUiTest.trackPixels(): IntArray {
    waitForIdle()
    return track().captureToImage().toPixelMap().buffer
  }

  @Test
  fun anUnsetTrackEndsInItsAccentStop() = runComposeUiTest {
    var accent = Color.Unspecified
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        accent = GlorianaTheme.colors.accent
        GlorianaSlider(
          name = NAME,
          hint = null,
          value = null,
          scale = SliderScale(0.0..1.0, SliderStep.Hundredth),
          rangeText = "0 to 1",
          shown = { it.toString() },
          onChange = {},
          trackModifier = Modifier.width(width).testTag(TRACK),
        )
      }
    }
    val pixels = track().captureToImage().toPixelMap()
    val accented = (0 until pixels.width).filter { x -> pixels[x, pixels.height / 2].matches(accent) }
    assertTrue(accented.isNotEmpty(), "the unset track should draw its stop")
    assertTrue(accented.all { it > pixels.width * 9 / 10 }, "the stop should sit at the track's end, was at $accented")
  }

  @Test
  fun unsettingByTouchFocusesTheTrackButShowsNoOutlineUntilTheKeyboardIsUsed() = runComposeUiTest {
    var accent = Color.Unspecified
    lateinit var inputModeManager: InputModeManager
    value = 0.5
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        accent = GlorianaTheme.colors.accent
        inputModeManager = LocalInputModeManager.current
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
    runOnIdle { inputModeManager.requestInputMode(InputMode.Touch) }
    onNodeWithContentDescription("Unset $NAME").performTouchInput { click() }
    track().assertIsFocused()
    val afterTouch = track().captureToImage().toPixelMap()
    runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
    waitForIdle()
    val withKeyboard = track().captureToImage().toPixelMap()
    assertTrue(
      hasAddedColor(before = afterTouch, after = withKeyboard, target = accent),
      "the outline should show only once the keyboard is used",
    )
  }

  @Test
  fun keyboardFocusDrawsFocusRingInAccentWhenNotSentAndWhenThumbShows() = runComposeUiTest {
    var accent = Color.Unspecified
    lateinit var focusManager: FocusManager
    lateinit var inputModeManager: InputModeManager
    value = null
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        accent = GlorianaTheme.colors.accent
        focusManager = LocalFocusManager.current
        inputModeManager = LocalInputModeManager.current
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
    runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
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
    near(target) && abs(alpha - target.alpha) <= COLOR_TOLERANCE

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
