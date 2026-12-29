package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val MID_SLIDE_MILLIS = 60L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SegmentIndicatorTest {
  @Test
  fun activeTabHeightMatchesCatalogueTargetOnCompactAndExpanded() =
    runSkikoComposeUiTest(Size(400f, 120f), Density(1f)) {
      val tabs = listOf(Segment("a", "Characters"), Segment("b", "Personas"))
      var widthClass by mutableStateOf(WidthClass.Compact)
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(widthClass, dark = false) {
          colors = GlorianaTheme.colors
          Box(Modifier.width(360.dp)) {
            SegmentedControl(tabs, selected = "a", onSelect = {}, width = SegmentWidth.Scrolling)
          }
        }
      }

      fun indicatorHeight(): Int {
        waitForIdle()
        val firstBounds = tabBounds("Characters")
        val probeX = (firstBounds.left.value + 4f).roundToInt()
        val pixels = onRoot().captureToImage().toPixelMap()
        val brightYs = (0 until pixels.height).filter { y ->
          pixels[probeX, y].near(colors.scheme.containerBright)
        }
        assertTrue(brightYs.isNotEmpty(), "Expected active tab indicator at x=$probeX")
        return brightYs.last() - brightYs.first() + 1
      }

      val touchExpected = ElizabethTokens.targetTouch.value.roundToInt()
      val touchHeight = indicatorHeight()
      assertTrue(
        abs(touchHeight - touchExpected) <= 2,
        "Expected compact indicator height ~$touchExpected px, got $touchHeight px",
      )

      widthClass = WidthClass.Expanded
      val denseExpected = ElizabethTokens.targetDense.value.roundToInt()
      val denseHeight = indicatorHeight()
      assertTrue(
        abs(denseHeight - denseExpected) <= 2,
        "Expected expanded indicator height ~$denseExpected px, got $denseHeight px",
      )
    }

  @Test
  fun activeNotchStretchesDuringSlideAndStandsStillWithReducedMotion() {
    fun notchWidthMidSlide(reducedMotion: Boolean): Int {
      var width = 0
      runSkikoComposeUiTest(Size(400f, 120f), Density(1f)) {
        val tabs = listOf(Segment("a", "First tab"), Segment("b", "Second tab"))
        var selected by mutableStateOf("a")
        lateinit var colors: LookColors
        setContent {
          GlorianaTheme(WidthClass.Compact, dark = true, reducedMotion = reducedMotion) {
            colors = GlorianaTheme.colors
            Box(Modifier.width(400.dp)) {
              SegmentedControl(tabs, selected = selected, onSelect = { selected = it }, width = SegmentWidth.Filling)
            }
          }
        }
        waitForIdle()

        val firstBounds = tabBounds("First tab")
        val notchY = (
          firstBounds.bottom.value - ElizabethTokens.focusOffset.value - ElizabethTokens.focusWidth.value / 2f
          ).roundToInt()

        fun accentSpan(): Int {
          val pixels = onRoot().captureToImage().toPixelMap()
          val xs = (0 until pixels.width).filter { x -> pixels[x, notchY].near(colors.accent) }
          assertTrue(xs.isNotEmpty(), "Expected accent notch at y=$notchY")
          return xs.last() - xs.first() + 1
        }

        val restWidth = accentSpan()
        val expectedRest = ElizabethTokens.iconInline.value.roundToInt()
        assertTrue(abs(restWidth - expectedRest) <= 2, "Expected rest notch ~$expectedRest px, got $restWidth px")

        mainClock.autoAdvance = false
        selected = "b"
        mainClock.advanceTimeBy(MID_SLIDE_MILLIS)
        width = accentSpan()
      }
      return width
    }

    val expectedRest = ElizabethTokens.iconInline.value.roundToInt()
    val animatedMid = notchWidthMidSlide(reducedMotion = false)
    val reducedMid = notchWidthMidSlide(reducedMotion = true)
    assertTrue(
      animatedMid > expectedRest + 4,
      "Expected notch to stretch mid-slide past $expectedRest px, got $animatedMid px",
    )
    assertTrue(
      abs(reducedMid - expectedRest) <= 2,
      "Expected reduced-motion notch ~$expectedRest px, got $reducedMid px",
    )
  }

  @Test
  fun indicatorCornersTightenOnPressAndDoNotStickWhenTheChoiceMovesOrItsSegmentLeavesMidPress() =
    runSkikoComposeUiTest(Size(400f, 120f), Density(1f)) {
      var tabs by mutableStateOf(listOf(Segment("a", "First"), Segment("b", "Second"), Segment("c", "Third")))
      var selected by mutableStateOf("c")
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = true) {
          colors = GlorianaTheme.colors
          Box(Modifier.width(360.dp)) {
            SegmentedControl(tabs, selected = selected, onSelect = { selected = it }, width = SegmentWidth.Filling)
          }
        }
      }
      waitForIdle()

      fun indicatorCornerIsTight(label: String): Boolean {
        val bounds = tabBounds(label)
        val cornerX = (bounds.left.value + 1f).roundToInt()
        val middleX = ((bounds.left + bounds.right).value / 2f).roundToInt()
        val y = (bounds.top.value + 1f).roundToInt()
        val pixels = onRoot().captureToImage().toPixelMap()
        val indicatorFill = pixels[middleX, y]
        assertTrue(!indicatorFill.near(colors.scheme.containerHigh), "Expected the indicator behind $label")
        return pixels[cornerX, y].near(indicatorFill)
      }

      assertTrue(!indicatorCornerIsTight("Third"), "Expected 8 dp corner at rest (track visible at +1,+1)")

      onTab("Third").performTouchInput { down(center) }
      waitForIdle()
      assertTrue(indicatorCornerIsTight("Third"), "Expected 4 dp tight corner while pressed")

      selected = "a"
      waitForIdle()
      assertTrue(!indicatorCornerIsTight("First"), "Expected 8 dp corner on the new choice, which nobody presses")
      onTab("Third").performTouchInput { up() }
      waitForIdle()
      assertEquals("c", selected)
      assertTrue(!indicatorCornerIsTight("Third"), "Expected 8 dp corner once the press has ended")

      onTab("Third").performTouchInput { down(center) }
      waitForIdle()
      assertTrue(indicatorCornerIsTight("Third"), "Expected 4 dp tight corner on the next press")

      tabs = listOf(Segment("a", "First"), Segment("b", "Second"))
      waitForIdle()
      tabs = listOf(Segment("a", "First"), Segment("b", "Second"), Segment("c", "Third"))
      waitForIdle()
      assertTrue(
        !indicatorCornerIsTight("Third"),
        "Expected indicator corner to return to 8 dp at rest after segment left composition mid-press",
      )
    }

  @Test
  fun segmentShowsHoverStateLayerAndFocusRing() =
    runSkikoComposeUiTest(Size(400f, 120f), Density(1f)) {
      val tabs = listOf(Segment("a", "First"), Segment("b", "Second"))
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = true) {
          colors = GlorianaTheme.colors
          Box(Modifier.width(360.dp).padding(12.dp)) {
            SegmentedControl(tabs, selected = "a", onSelect = {}, width = SegmentWidth.Filling)
          }
        }
      }
      waitForIdle()

      val secondTab = onTab("Second")
      val bounds = secondTab.getBoundsInRoot()
      val probeX = (bounds.left.value + 10f).roundToInt()
      val probeY = (bounds.top.value + 10f).roundToInt()

      secondTab.performMouseInput { enter(center) }
      waitForIdle()
      val expectedHover = colors.textMuted
        .copy(alpha = ElizabethTokens.stateLayerHover)
        .compositeOver(colors.scheme.containerHigh)
      val hoveredPixel = onRoot().captureToImage().toPixelMap()[probeX, probeY]
      assertTrue(
        hoveredPixel.near(expectedHover),
        "Expected hover state layer $expectedHover on inactive segment, got $hoveredPixel",
      )

      secondTab.requestFocus()
      waitForIdle()
      val ringY = (bounds.top.value - ElizabethTokens.focusOffset.value - ElizabethTokens.focusWidth.value / 2f)
        .roundToInt()
      val ringPixel = onRoot().captureToImage().toPixelMap()[probeX, ringY]
      assertTrue(
        ringPixel.near(colors.accent),
        "Expected accent focus ring above focused segment at ($probeX,$ringY), got $ringPixel",
      )
    }
}
