package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_drop_down
import dev.marzahn.gloriana.ui.resources.ic_favorite
import dev.marzahn.gloriana.ui.resources.ic_favorite_filled
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.ic_person_filled
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val BOX_TAG = "control-box"
private const val CONTROL_TAG = "control"
private const val MID_MOTION_MILLIS = 50L
private const val MARK_MID_MILLIS = 30L
private const val SETTLE_MILLIS = 1_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ChoicesAndChipTest {
  @Test
  fun switchThumbGrowsWhenOnAndOnPressAndHonoursReducedMotion() =
    runSkikoComposeUiTest(Size(120f, 120f), Density(1f)) {
      var checked by mutableStateOf(false)
      var reduced by mutableStateOf(false)
      var clicks = 0
      val source = MutableInteractionSource()
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.Compact, dark = true, reducedMotion = reduced) {
          colors = GlorianaTheme.colors
          Box(Modifier.testTag(BOX_TAG).background(colors.canvas).padding(16.dp)) {
            GlorianaSwitch(
              checked = checked,
              onCheckedChange = {
                clicks++
                checked = it
              },
              modifier = Modifier.testTag(CONTROL_TAG),
              label = "Streaming",
              interactionSource = source,
            )
          }
        }
      }
      waitForIdle()

      val control = onNodeWithTag(CONTROL_TAG)
      control.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
      control.assertIsOff()
      val offSpan = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().interiorThumbSpan(colors.textSubtle)
      assertTrue(offSpan.count() >= ElizabethTokens.switchThumbOff.value.roundToInt() - 2)

      mainClock.autoAdvance = false
      control.performClick()
      assertEquals(1, clicks)
      mainClock.advanceTimeBy(MID_MOTION_MILLIS)
      control.assertIsOn()
      val midSpan = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().interiorThumbSpan(colors.accentFg)
      mainClock.advanceTimeBy(SETTLE_MILLIS)
      val onSpan = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().interiorThumbSpan(colors.accentFg)
      assertTrue(onSpan.first > offSpan.first + 8, "Expected thumb to travel right from $offSpan to $onSpan")
      assertTrue(midSpan.first in (offSpan.first + 1) until onSpan.first, "Expected thumb mid-travel, got $midSpan")
      assertTrue(onSpan.count() >= ElizabethTokens.switchThumbOn.value.roundToInt() - 1)

      val press = PressInteraction.Press(Offset.Zero)
      source.tryEmit(press)
      mainClock.advanceTimeBy(SETTLE_MILLIS)
      val pressedSpan = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().interiorThumbSpan(colors.accentFg)
      assertTrue(pressedSpan.count() > onSpan.count(), "Expected pressed thumb larger than on rest")
      source.tryEmit(PressInteraction.Release(press))
      mainClock.advanceTimeBy(SETTLE_MILLIS)

      reduced = true
      mainClock.advanceTimeByFrame()
      checked = false
      mainClock.advanceTimeByFrame()
      mainClock.advanceTimeByFrame()
      val resetSpan = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().interiorThumbSpan(colors.textSubtle)
      assertEquals(offSpan.first, resetSpan.first)
    }

  @Test
  fun switchShowsHaloFocusDisabledColoursAndIconsVariant() =
    runSkikoComposeUiTest(Size(120f, 120f), Density(1f)) {
      var checked by mutableStateOf(false)
      var enabled by mutableStateOf(true)
      var icons by mutableStateOf(false)
      var clicks = 0
      val source = MutableInteractionSource()
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.Compact, dark = true, reducedMotion = true) {
          colors = GlorianaTheme.colors
          Box(Modifier.testTag(BOX_TAG).background(colors.canvas).padding(16.dp)) {
            GlorianaSwitch(
              checked = checked,
              onCheckedChange = { clicks++ },
              modifier = Modifier.testTag(CONTROL_TAG),
              enabled = enabled,
              icons = icons,
              interactionSource = source,
            )
          }
        }
      }
      waitForIdle()

      val offSpan = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().interiorThumbSpan(colors.textSubtle)
      val hover = HoverInteraction.Enter()
      source.tryEmit(hover)
      waitForIdle()
      val hoveredPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val expectedHalo = colors.text.copy(alpha = ElizabethTokens.stateLayerHover).compositeOver(colors.canvas)
      val haloProbeY = hoveredPixels.height / 2 - ElizabethTokens.switchHeight.value.roundToInt() / 2 - 4
      assertTrue(hoveredPixels[offSpan.first + offSpan.count() / 2, haloProbeY].isCloseTo(expectedHalo))
      source.tryEmit(HoverInteraction.Exit(hover))

      val focus = FocusInteraction.Focus()
      source.tryEmit(focus)
      waitForIdle()
      val focusedPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val ringY = focusedPixels.height / 2 - ElizabethTokens.switchHeight.value.roundToInt() / 2 -
        (ElizabethTokens.focusOffset + ElizabethTokens.focusWidth / 2).value.roundToInt()
      assertTrue(focusedPixels[focusedPixels.width / 2, ringY].isCloseTo(colors.accent))
      source.tryEmit(FocusInteraction.Unfocus(focus))

      icons = true
      waitForIdle()
      val iconsPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val iconsSpan = iconsPixels.interiorThumbSpan(colors.textSubtle)
      assertTrue(iconsSpan.count() >= ElizabethTokens.switchThumbOn.value.roundToInt() - 1)
      val iconCenterPixel = iconsPixels[iconsSpan.first + iconsSpan.count() / 2, iconsPixels.height / 2]
      assertTrue(iconCenterPixel.isCloseTo(colors.surface2, 0.25f))

      icons = false
      checked = true
      enabled = false
      waitForIdle()
      val disabledPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val disabledTrack = colors.text.copy(alpha = ElizabethTokens.disabledContainerAlpha).compositeOver(colors.canvas)
      val trackLeftX = disabledPixels.width / 2 - ElizabethTokens.switchWidth.value.roundToInt() / 2 + 6
      val thumbRightX = disabledPixels.width / 2 + ElizabethTokens.switchWidth.value.roundToInt() / 2 - 12
      assertTrue(disabledPixels[trackLeftX, disabledPixels.height / 2].isCloseTo(disabledTrack))
      assertTrue(disabledPixels[thumbRightX, disabledPixels.height / 2].isCloseTo(colors.raised))
      onNodeWithTag(CONTROL_TAG).performClick()
      assertEquals(0, clicks)
    }

  @Test
  fun checkboxShowsMarksScaleInvalidAndDisabledColours() =
    runSkikoComposeUiTest(Size(120f, 120f), Density(1f)) {
      var boxState by mutableStateOf(ToggleableState.Off)
      var invalid by mutableStateOf(false)
      var enabled by mutableStateOf(true)
      var reduced by mutableStateOf(false)
      var clicks = 0
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.Compact, reducedMotion = reduced) {
          colors = GlorianaTheme.colors
          Box(Modifier.testTag(BOX_TAG).background(colors.canvas).padding(16.dp)) {
            GlorianaCheckbox(
              state = boxState,
              onClick = { clicks++ },
              modifier = Modifier.testTag(CONTROL_TAG),
              enabled = enabled,
              invalid = invalid,
            )
          }
        }
      }
      waitForIdle()

      val box = onNodeWithTag(CONTROL_TAG)
      box.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
      box.assertIsOff()

      mainClock.autoAdvance = false
      boxState = ToggleableState.On
      mainClock.advanceTimeBy(MARK_MID_MILLIS)
      val midCount = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().centerBoxMarkCount(6)
      mainClock.advanceTimeBy(SETTLE_MILLIS)
      box.assertIsOn()
      val onPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val settledCount = onPixels.centerBoxMarkCount(6)
      assertTrue(onPixels.hasPixelCloseTo(colors.accent), "Expected checked fill in accent")
      assertTrue(settledCount > midCount, "Expected check mark to scale up from $midCount to $settledCount px")

      reduced = true
      mainClock.advanceTimeBy(SETTLE_MILLIS)
      boxState = ToggleableState.Indeterminate
      invalid = true
      mainClock.advanceTimeByFrame()
      mainClock.advanceTimeByFrame()
      box.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Indeterminate))
      val mixedInvalidPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      assertTrue(mixedInvalidPixels.hasPixelCloseTo(colors.danger))
      assertTrue(mixedInvalidPixels.hasPixelCloseTo(colors.onDanger))

      invalid = false
      enabled = false
      mainClock.advanceTimeByFrame()
      mainClock.advanceTimeByFrame()
      val disabledPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val expectedDisabledFill = colors.text.copy(alpha = ElizabethTokens.disabledAlpha).compositeOver(colors.canvas)
      assertTrue(disabledPixels.hasPixelCloseTo(expectedDisabledFill))
      assertTrue(disabledPixels.hasPixelCloseTo(colors.raised))
      box.performClick()
      assertEquals(0, clicks)
    }

  @Test
  fun aMixedCheckboxTurnedOffFadesOutAsItsDash() =
    runSkikoComposeUiTest(Size(120f, 120f), Density(1f)) {
      var boxState by mutableStateOf(ToggleableState.On)
      setContent {
        GlorianaTheme(WidthClass.Compact, reducedMotion = false) {
          Box(Modifier.testTag(BOX_TAG).background(GlorianaTheme.colors.canvas).padding(16.dp)) {
            GlorianaCheckbox(state = boxState, onClick = {})
          }
        }
      }
      fun markHeight(): Int =
        onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().centerBoxMarkRows(6).distinct().size
      waitForIdle()
      val tickHeight = markHeight()

      boxState = ToggleableState.Indeterminate
      waitForIdle()
      mainClock.autoAdvance = false
      boxState = ToggleableState.Off
      mainClock.advanceTimeBy(MARK_MID_MILLIS)
      val fadingHeight = markHeight()
      assertTrue(
        fadingHeight in 1..tickHeight / 2,
        "Expected a flat dash mid-fade, got a mark $fadingHeight px high beside a tick of $tickHeight px",
      )
    }

  @Test
  fun checkboxAndRadioShowHaloAndFocusRing() =
    runSkikoComposeUiTest(Size(120f, 120f), Density(1f)) {
      var showRadio by mutableStateOf(false)
      val source = MutableInteractionSource()
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.Compact, reducedMotion = true) {
          colors = GlorianaTheme.colors
          Box(Modifier.testTag(BOX_TAG).background(colors.canvas).padding(16.dp)) {
            if (showRadio) {
              GlorianaRadioButton(selected = false, onClick = {}, interactionSource = source)
            } else {
              GlorianaCheckbox(checked = false, onCheckedChange = {}, interactionSource = source)
            }
          }
        }
      }
      waitForIdle()

      fun assertHaloAndRing(markSizePx: Int) {
        val hover = HoverInteraction.Enter()
        source.tryEmit(hover)
        waitForIdle()
        val hovered = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
        val expectedHalo = colors.text.copy(alpha = ElizabethTokens.stateLayerHover).compositeOver(colors.canvas)
        assertTrue(hovered[hovered.width / 2, hovered.height / 2 - markSizePx / 2 - 6].isCloseTo(expectedHalo))
        source.tryEmit(HoverInteraction.Exit(hover))

        val focus = FocusInteraction.Focus()
        source.tryEmit(focus)
        waitForIdle()
        val focused = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
        val ringY = focused.height / 2 - markSizePx / 2 -
          (ElizabethTokens.focusOffset + ElizabethTokens.focusWidth / 2).value.roundToInt()
        assertTrue(focused[focused.width / 2, ringY].isCloseTo(colors.accent))
        source.tryEmit(FocusInteraction.Unfocus(focus))
        waitForIdle()
      }

      assertHaloAndRing(ElizabethTokens.choiceSize.value.roundToInt())
      showRadio = true
      waitForIdle()
      assertHaloAndRing(ElizabethTokens.choiceRadio.value.roundToInt())
    }

  @Test
  fun radioButtonShowsInnerDotScaleSemanticsAndDisabledColours() =
    runSkikoComposeUiTest(Size(120f, 120f), Density(1f)) {
      var selected by mutableStateOf(false)
      var enabled by mutableStateOf(true)
      var clicks = 0
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.Compact, reducedMotion = false) {
          colors = GlorianaTheme.colors
          Box(Modifier.testTag(BOX_TAG).background(colors.canvas).padding(16.dp)) {
            GlorianaRadioButton(
              selected = selected,
              onClick = {
                clicks++
                selected = true
              },
              modifier = Modifier.testTag(CONTROL_TAG),
              enabled = enabled,
            )
          }
        }
      }
      waitForIdle()

      val radio = onNodeWithTag(CONTROL_TAG)
      radio.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
      assertFalse(onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().hasPixelCloseTo(colors.accent))

      mainClock.autoAdvance = false
      radio.performClick()
      assertEquals(1, clicks)
      mainClock.advanceTimeBy(MARK_MID_MILLIS)
      val midDotCount = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().centerBoxAccentCount(colors.accent, 5)
      mainClock.advanceTimeBy(SETTLE_MILLIS)
      radio.assertIsSelected()
      val settledDotCount = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap().centerBoxAccentCount(colors.accent, 5)
      assertTrue(settledDotCount > midDotCount, "Expected radio dot to scale from $midDotCount to $settledDotCount")

      enabled = false
      mainClock.advanceTimeBy(SETTLE_MILLIS)
      val disabledPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val expectedDisabledDot = colors.text.copy(alpha = ElizabethTokens.disabledAlpha).compositeOver(colors.canvas)
      assertTrue(disabledPixels[disabledPixels.width / 2, disabledPixels.height / 2].isCloseTo(expectedDisabledDot))
      radio.performClick()
      assertEquals(1, clicks)
    }

  @Test
  fun filterChipOwnsFilledIconDropsOutlineOnSelectedAndSplitsDisabled() =
    runSkikoComposeUiTest(Size(260f, 120f), Density(1f)) {
      var selected by mutableStateOf(false)
      var enabled by mutableStateOf(true)
      var clicks = 0
      val source = MutableInteractionSource()
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.Compact, reducedMotion = true) {
          colors = GlorianaTheme.colors
          Box(Modifier.testTag(BOX_TAG).background(colors.canvas).padding(16.dp)) {
            GlorianaFilterChip(
              label = "Alice",
              selected = selected,
              onClick = { clicks++ },
              leadingIcon = Res.drawable.ic_person,
              selectedLeadingIcon = Res.drawable.ic_person_filled,
              modifier = Modifier.testTag(CONTROL_TAG),
              enabled = enabled,
              interactionSource = source,
            )
          }
        }
      }
      waitForIdle()

      val chip = onNodeWithTag(CONTROL_TAG)
      val offPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val probeX = offPixels.width / 2
      val probeY = offPixels.height / 2 - ElizabethTokens.targetDense.value.roundToInt() / 2 + 3
      assertTrue(offPixels.hasPixelCloseTo(colors.borderStrong))
      assertTrue(offPixels[probeX, probeY].isCloseTo(colors.canvas))

      val chipBounds = chip.fetchSemanticsNode().boundsInRoot
      val iconXs = (chipBounds.left + ElizabethTokens.space12.value).roundToInt() until
        (chipBounds.left + ElizabethTokens.space12.value + ElizabethTokens.iconInline.value).roundToInt()
      val iconYs = (offPixels.height / 2 - ElizabethTokens.iconInline.value.roundToInt() / 2) until
        (offPixels.height / 2 + ElizabethTokens.iconInline.value.roundToInt() / 2)
      val offIconCount = offPixels.countPixelsInRect(iconXs, iconYs, colors.textMuted)

      selected = true
      waitForIdle()
      val onPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val borderY = offPixels.height / 2 - ElizabethTokens.targetDense.value.roundToInt() / 2
      assertTrue(onPixels[probeX, probeY].isCloseTo(colors.accentSoft))
      assertTrue(onPixels[probeX, borderY].isCloseTo(colors.accentSoft))
      val onIconCount = onPixels.countPixelsInRect(iconXs, iconYs, colors.accentText)
      assertTrue(onIconCount > offIconCount + 10, "Expected filled person icon ($onIconCount vs $offIconCount)")

      val hover = HoverInteraction.Enter()
      source.tryEmit(hover)
      waitForIdle()
      val hoveredFill = colors.accentText.copy(alpha = ElizabethTokens.stateLayerHover).compositeOver(colors.accentSoft)
      assertTrue(onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()[probeX, probeY].isCloseTo(hoveredFill))
      source.tryEmit(HoverInteraction.Exit(hover))

      enabled = false
      waitForIdle()
      chip.performClick()
      assertEquals(0, clicks)
      val disabledFill = colors.text.copy(alpha = ElizabethTokens.disabledContainerAlpha).compositeOver(colors.canvas)
      assertTrue(onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()[probeX, probeY].isCloseTo(disabledFill))
    }

  @Test
  fun pickerFilterChipExposesButtonSemanticsRotatesArrowShowsFocusAndTouchClearTarget() =
    runSkikoComposeUiTest(Size(260f, 120f), Density(1f)) {
      var expanded by mutableStateOf(false)
      var showClear by mutableStateOf(false)
      var clears = 0
      val source = MutableInteractionSource()
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.Compact, reducedMotion = true) {
          colors = GlorianaTheme.colors
          Box(Modifier.testTag(BOX_TAG).background(colors.canvas).padding(16.dp)) {
            GlorianaFilterChip(
              label = "Alice",
              selected = showClear,
              onClick = {},
              leadingIcon = Res.drawable.ic_person,
              selectedLeadingIcon = Res.drawable.ic_person_filled,
              trailingIcon = Res.drawable.ic_arrow_drop_down.takeIf { !showClear },
              clear = if (showClear) FilterChipClear("Clear character") { clears++ } else null,
              modifier = Modifier.testTag(CONTROL_TAG),
              picker = true,
              expanded = expanded,
              interactionSource = source,
            )
          }
        }
      }
      waitForIdle()

      val chip = onNodeWithTag(CONTROL_TAG)
      chip.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
      chip.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
      val chipBounds = chip.fetchSemanticsNode().boundsInRoot
      val collapsedPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val arrowRightX = (chipBounds.right - ElizabethTokens.space12.value).roundToInt()
      val arrowXs = (arrowRightX - ElizabethTokens.iconInline.value.roundToInt()) until arrowRightX
      val arrowYs = (collapsedPixels.height / 2 - ElizabethTokens.iconInline.value.roundToInt() / 2) until
        (collapsedPixels.height / 2 + ElizabethTokens.iconInline.value.roundToInt() / 2)
      val collapsedArrowY = collapsedPixels.meanYInRect(arrowXs, arrowYs, colors.textMuted)

      expanded = true
      waitForIdle()
      chip.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
      val expandedArrowY = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
        .meanYInRect(arrowXs, arrowYs, colors.textMuted)
      assertTrue(expandedArrowY > collapsedArrowY + 0.2f, "Expected arrow flip ($collapsedArrowY vs $expandedArrowY)")

      val focus = FocusInteraction.Focus()
      source.tryEmit(focus)
      waitForIdle()
      val focusedPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val ringY = focusedPixels.height / 2 - ElizabethTokens.targetDense.value.roundToInt() / 2 -
        (ElizabethTokens.focusOffset + ElizabethTokens.focusWidth / 2).value.roundToInt()
      assertTrue(focusedPixels[focusedPixels.width / 2, ringY].isCloseTo(colors.accent))
      source.tryEmit(FocusInteraction.Unfocus(focus))

      showClear = true
      waitForIdle()
      val clearNode = onNodeWithContentDescription("Clear character")
      val clearBounds = clearNode.getBoundsInRoot()
      assertTrue(clearBounds.right - clearBounds.left >= ElizabethTokens.targetTouch)
      assertTrue(clearBounds.bottom - clearBounds.top >= ElizabethTokens.targetTouch)
      clearNode.performClick()
      assertEquals(1, clears)
    }

  @Test
  fun pressAndFocusOnAPhoneChipsClearButtonStayInsideTheChipAndOffItsName() =
    assertClearButtonFeedbackStaysInsideTheChipAndOffItsName(WidthClass.Compact)

  @Test
  fun pressAndFocusOnADenseChipsClearButtonStayInsideTheChipAndOffItsName() =
    assertClearButtonFeedbackStaysInsideTheChipAndOffItsName(WidthClass.Expanded)

  private fun assertClearButtonFeedbackStaysInsideTheChipAndOffItsName(widthClass: WidthClass) =
    runSkikoComposeUiTest(Size(260f, 120f), Density(1f)) {
      lateinit var focusManager: FocusManager
      lateinit var inputModeManager: InputModeManager
      setContent {
        focusManager = LocalFocusManager.current
        inputModeManager = LocalInputModeManager.current
        GlorianaTheme(widthClass, reducedMotion = true) {
          Box(Modifier.background(GlorianaTheme.colors.canvas).padding(24.dp)) {
            GlorianaFilterChip(
              label = "Alice",
              selected = true,
              onClick = {},
              leadingIcon = Res.drawable.ic_person,
              clear = FilterChipClear("Clear character") {},
              modifier = Modifier.testTag(CONTROL_TAG),
              picker = true,
            )
          }
        }
      }
      waitForIdle()
      val chip = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().boundsInRoot
      val name = onNodeWithText("Alice", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
      val insideChipPastName = Rect(name.right, chip.top, chip.right, chip.bottom)
      val clearButton = onNodeWithContentDescription("Clear character")
      val atRest = onRoot().captureToImage().toPixelMap()

      fun assertDrawsOnlyPastName(state: String) {
        waitForIdle()
        val changed = onRoot().captureToImage().toPixelMap().pixelsUnlike(atRest)
        assertTrue(changed.isNotEmpty(), "$state draws nothing")
        val outside = changed.filterNot { it in insideChipPastName }
        assertTrue(outside.isEmpty(), "$state draws outside $insideChipPastName, at $outside")
      }

      runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
      clearButton.requestFocus()
      assertDrawsOnlyPastName("focus")

      runOnIdle {
        focusManager.clearFocus()
        inputModeManager.requestInputMode(InputMode.Touch)
      }
      clearButton.performTouchInput { down(center) }
      assertDrawsOnlyPastName("press")
    }

  @Test
  fun toggleFilterChipExposesCheckboxRoleAndToggleableState() =
    runSkikoComposeUiTest(Size(220f, 100f), Density(1f)) {
      var selected by mutableStateOf(false)
      setContent {
        GlorianaTheme(WidthClass.Compact, reducedMotion = true) {
          GlorianaFilterChip(
            label = "Favourites",
            selected = selected,
            onClick = { selected = !selected },
            leadingIcon = Res.drawable.ic_favorite,
            selectedLeadingIcon = Res.drawable.ic_favorite_filled,
            modifier = Modifier.testTag(CONTROL_TAG),
          )
        }
      }
      waitForIdle()

      val chip = onNodeWithTag(CONTROL_TAG)
      chip.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
      chip.assertIsOff()
      chip.performClick()
      waitForIdle()
      chip.assertIsOn()
    }

  @Test
  fun radioRowShowsHaloOnControlWithoutFillingRowBackground() =
    runSkikoComposeUiTest(Size(260f, 100f), Density(1f)) {
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = true) {
          colors = GlorianaTheme.colors
          Box(Modifier.testTag(BOX_TAG).background(colors.canvas).padding(8.dp)) {
            GlorianaRadioRow(
              label = "Option A",
              line = "Details",
              selected = false,
              onSelect = {},
              modifier = Modifier.testTag(CONTROL_TAG),
            )
          }
        }
      }
      waitForIdle()

      val rowBounds = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().boundsInRoot
      val rowRightX = (rowBounds.right - 8f).roundToInt()
      val rowMidY = ((rowBounds.top + rowBounds.bottom) / 2f).roundToInt()
      val haloX = (rowBounds.left + 8f).roundToInt()

      onNodeWithTag(CONTROL_TAG).performMouseInput { enter(center) }
      waitForIdle()

      val hoveredPixels = onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
      val expectedHalo = colors.text.copy(alpha = ElizabethTokens.stateLayerHover).compositeOver(colors.canvas)
      assertTrue(hoveredPixels[rowRightX, rowMidY].isCloseTo(colors.canvas))
      assertTrue(hoveredPixels[haloX, rowMidY].isCloseTo(expectedHalo))
    }

  private fun PixelMap.interiorThumbSpan(target: Color): IntRange {
    val midY = height / 2
    val trackHalf = ElizabethTokens.switchWidth.value.roundToInt() / 2
    val borderPx = ElizabethTokens.focusWidth.value.roundToInt() + 1
    val startX = width / 2 - trackHalf + borderPx
    val endX = width / 2 + trackHalf - borderPx
    val xs = (startX..endX).filter { x -> this[x, midY].isCloseTo(target, tolerance = 0.25f) }
    assertTrue(xs.isNotEmpty(), "Expected thumb pixels matching $target in $startX..$endX")
    return xs.first()..xs.last()
  }

  private fun PixelMap.pixelsUnlike(other: PixelMap): List<Offset> =
    (0 until height).flatMap { y ->
      (0 until width).filter { x -> this[x, y] != other[x, y] }.map { x -> Offset(x.toFloat(), y.toFloat()) }
    }

  private fun PixelMap.hasPixelCloseTo(target: Color): Boolean = countPixelsCloseTo(target) > 0

  private fun PixelMap.countPixelsCloseTo(target: Color, tolerance: Float = 0.04f): Int {
    var count = 0
    for (y in 0 until height) {
      for (x in 0 until width) {
        if (this[x, y].isCloseTo(target, tolerance)) count++
      }
    }
    return count
  }

  private fun PixelMap.centerBoxMarkCount(halfSize: Int): Int = centerBoxMarkRows(halfSize).size

  private fun PixelMap.centerBoxMarkRows(halfSize: Int): List<Int> {
    val cx = width / 2
    val cy = height / 2
    val fill = this[cx, cy - halfSize]
    return ((cy - halfSize)..(cy + halfSize)).flatMap { y ->
      ((cx - halfSize)..(cx + halfSize)).filter { x -> !this[x, y].isCloseTo(fill, tolerance = 0.12f) }.map { y }
    }
  }

  private fun PixelMap.centerBoxAccentCount(target: Color, halfSize: Int): Int {
    val cx = width / 2
    val cy = height / 2
    var count = 0
    for (y in (cy - halfSize)..(cy + halfSize)) {
      for (x in (cx - halfSize)..(cx + halfSize)) {
        if (this[x, y].isCloseTo(target, tolerance = 0.2f)) count++
      }
    }
    return count
  }

  private fun PixelMap.countPixelsInRect(xs: IntRange, ys: IntRange, target: Color): Int {
    var count = 0
    for (y in ys) {
      for (x in xs) {
        if (this[x, y].isCloseTo(target, tolerance = 0.25f)) count++
      }
    }
    return count
  }

  private fun PixelMap.meanYInRect(xs: IntRange, ys: IntRange, target: Color): Float {
    var sumY = 0f
    var count = 0
    for (y in ys) {
      for (x in xs) {
        if (this[x, y].isCloseTo(target, tolerance = 0.25f)) {
          sumY += y
          count++
        }
      }
    }
    assertTrue(count > 0, "Expected matching pixels in rect $xs x $ys")
    return sumY / count
  }
}
