package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class BackButtonTest {
  private val label = "Settings"
  private val phone = 400.dp
  private val medium = 700.dp
  private val expanded = 900.dp
  private val gutter = 16.dp
  private val rowHeight = 48.dp

  @HeavyScreenshot
  @Test
  fun pressingHoveringAndFocusingCoverArrowAndWordsAsOneControl() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    lateinit var focusManager: FocusManager
    lateinit var inputModeManager: InputModeManager
    setContent {
      focusManager = LocalFocusManager.current
      inputModeManager = LocalInputModeManager.current
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.width(phone).background(canvas).padding(horizontal = gutter)) {
          BackButton(label, onBack = {})
        }
      }
    }
    val button = onNode(hasClickAction())
    val bounds = button.getBoundsInRoot()
    val wordsX = (bounds.right - 20.dp).coerceAtLeast(36.dp)
    val fillStartSampleX = 11.dp
    val fillEndSampleX = bounds.right - 4.dp
    val midY = 24.dp

    val atRest = onRoot().captureToImage().toPixelMap()
    assertColorNear(canvas, atRest.at(fillStartSampleX, midY, density))
    assertColorNear(canvas, atRest.at(fillEndSampleX, midY, density))

    val pressedFill = LightLookColors.text.copy(alpha = ElizabethTokens.stateLayerPressed).compositeOver(canvas)
    val hoveredFill = LightLookColors.text.copy(alpha = ElizabethTokens.stateLayerHover).compositeOver(canvas)

    runOnIdle { inputModeManager.requestInputMode(InputMode.Touch) }
    onRoot().performTouchInput { down(Offset(with(density) { wordsX.toPx() }, with(density) { midY.toPx() })) }
    mainClock.advanceTimeBy(500)
    val pressed = onRoot().captureToImage().toPixelMap()
    assertColorNear(pressedFill, pressed.at(fillStartSampleX, midY, density))
    assertColorNear(pressedFill, pressed.at(fillEndSampleX, midY, density))
    assertColorNear(pressedFill, pressed.at(wordsX, 6.dp, density))
    assertColorNear(pressedFill, pressed.at(wordsX, 42.dp, density))
    assertColorNear(canvas, pressed.at(7.dp, midY, density))
    assertColorNear(canvas, pressed.at(wordsX, 3.dp, density))
    onRoot().performTouchInput { up() }
    mainClock.advanceTimeBy(500)
    val afterRelease = onRoot().captureToImage().toPixelMap()
    assertColorNear(canvas, afterRelease.at(fillStartSampleX, midY, density))
    assertColorNear(canvas, afterRelease.at(5.dp, midY, density))

    onRoot().performMouseInput { moveTo(Offset(with(density) { wordsX.toPx() }, with(density) { midY.toPx() })) }
    mainClock.advanceTimeBy(500)
    val hovered = onRoot().captureToImage().toPixelMap()
    assertColorNear(hoveredFill, hovered.at(fillStartSampleX, midY, density))
    assertColorNear(hoveredFill, hovered.at(fillEndSampleX, midY, density))
    onRoot().performMouseInput { exit() }
    mainClock.advanceTimeBy(500)

    runOnIdle {
      focusManager.clearFocus(force = true)
      inputModeManager.requestInputMode(InputMode.Keyboard)
    }
    button.requestFocus()
    waitForIdle()
    val focused = onRoot().captureToImage().toPixelMap()
    val midX = (8.dp + bounds.right) / 2
    val ring = LightLookColors.accent
    assertColorNear(ring, focused.at(5.dp, midY, density))
    assertTrue(listOf(2.dp, 3.dp, 4.dp).any { focused.at(bounds.right + it, midY, density).near(ring) })
    assertColorNear(ring, focused.at(midX, 1.dp, density))
    assertColorNear(ring, focused.at(midX, 47.dp, density))
  }

  @HeavyUi
  @Test
  fun tappingAnywhereInThe48dpTargetGoesBackAndPastTheEndDoesNot() = runComposeUiTest {
    var taps = 0
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Box(Modifier.width(phone).padding(horizontal = gutter)) {
          BackButton(label, onBack = { taps += 1 })
        }
      }
    }
    val bounds = onNode(hasClickAction()).getBoundsInRoot()
    val wordsX = (bounds.right - 20.dp).coerceAtLeast(36.dp)

    val insidePoints = listOf(
      2.dp to 2.dp,
      20.dp to 24.dp,
      wordsX to 2.dp,
      wordsX to 24.dp,
      wordsX to 46.dp,
      (bounds.right - 2.dp) to 24.dp,
    )
    insidePoints.forEachIndexed { index, (x, y) ->
      onRoot().performTouchInput { click(Offset(with(density) { x.toPx() }, with(density) { y.toPx() })) }
      assertEquals(index + 1, taps, "tap at ($x, $y) should go back")
    }

    listOf(bounds.right + 4.dp, 300.dp).forEach { x ->
      onRoot().performTouchInput { click(Offset(with(density) { x.toPx() }, with(density) { 24.dp.toPx() })) }
    }
    assertEquals(insidePoints.size, taps)
  }

  @HeavyUi
  @Test
  fun aScreenReaderFindsOneButtonNamedByItsWordsWithNoSecondNodeForTheArrow() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Box(Modifier.width(phone).padding(horizontal = gutter)) {
          BackButton(label, onBack = {})
        }
      }
    }
    val clickables = onAllNodes(hasClickAction()).fetchSemanticsNodes()
    assertEquals(1, clickables.size)
    assertEquals(1, onAllNodesWithText(label).fetchSemanticsNodes().size)
    assertEquals(0, onAllNodesWithContentDescription(label).fetchSemanticsNodes().size)

    val config = onNodeWithText(label).fetchSemanticsNode().config
    assertEquals(Role.Button, config.getOrNull(SemanticsProperties.Role))
    assertEquals(listOf(label), config.getOrNull(SemanticsProperties.Text)?.map { it.text })
    assertTrue(hasClickAction().matches(onNodeWithText(label).fetchSemanticsNode()))
  }

  @HeavyScreenshot
  @TestFactory
  fun theArrowInkSitsOnTheGutterAcrossWidthsAndDirections(): List<DynamicTest> =
    listOf(phone, medium, expanded).flatMap { width ->
      LayoutDirection.entries.map { direction ->
        DynamicTest.dynamicTest("$width $direction") {
          runComposeUiTest {
            var themeGutter = 0.dp
            setContent {
              CompositionLocalProvider(LocalLayoutDirection provides direction) {
                GlorianaTheme(WidthClass.of(width), dark = false) {
                  themeGutter = GlorianaTheme.gutter
                  Box(
                    Modifier
                      .width(width)
                      .background(LightLookColors.canvas)
                      .padding(horizontal = GlorianaTheme.gutter),
                  ) {
                    BackButton(label, onBack = {})
                  }
                }
              }
            }
            val bounds = onNodeWithText(label).getBoundsInRoot()
            assertEquals(rowHeight, bounds.height, "$width $direction row height")

            val pixels = onRoot().captureToImage().toPixelMap()
            val inked = (0 until pixels.width).filter { x ->
              (0 until pixels.height).any { y -> !pixels[x, y].near(LightLookColors.canvas) }
            }
            assertTrue(inked.isNotEmpty(), "$width $direction should draw ink")
            if (direction == LayoutDirection.Ltr) {
              assertOn(themeGutter, with(density) { inked.first().toDp() }, "$width LTR arrow ink start")
            } else {
              assertOn(width - themeGutter, with(density) { (inked.last() + 1).toDp() }, "$width RTL arrow ink end")
            }
          }
        }
      }
    }

  @HeavyScreenshot
  @Test
  fun largeTextKeeps10dpAroundTheWordsLineAnd4dpAroundTheFill() = runComposeUiTest {
    setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2f)) {
        GlorianaTheme(WidthClass.Compact, dark = false) {
          Column(Modifier.width(phone).background(LightLookColors.canvas)) {
            Box(Modifier.padding(horizontal = GlorianaTheme.gutter)) {
              BackButton(label, onBack = {})
            }
            Text(
              label,
              Modifier.testTag("words-line"),
              style = GlorianaTheme.type.material.labelLarge,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
      }
    }
    val bounds = onNode(hasClickAction()).getBoundsInRoot()
    val wordsLineHeight = onNodeWithTag("words-line").getBoundsInRoot().height
    val wordsX = (bounds.right - 20.dp).coerceAtLeast(36.dp)
    val midY = bounds.height / 2
    onRoot().performTouchInput { down(Offset(with(density) { wordsX.toPx() }, with(density) { midY.toPx() })) }
    mainClock.advanceTimeBy(500)

    val pixels = onRoot().captureToImage().toPixelMap()
    val sampleX = with(density) { wordsX.toPx() }.roundToInt().coerceIn(0, pixels.width - 1)
    val rowBottomPx = with(density) { bounds.height.toPx() }.roundToInt().coerceAtMost(pixels.height)
    val pressedFill =
      LightLookColors.text.copy(alpha = ElizabethTokens.stateLayerPressed).compositeOver(LightLookColors.canvas)
    val fillYs = (0 until rowBottomPx).filter { y -> pixels[sampleX, y].near(pressedFill) }
    assertTrue(fillYs.isNotEmpty(), "pressed fill should be drawn at 200% text")

    val fillTop = with(density) { fillYs.first().toDp() }
    val fillBottom = with(density) { (fillYs.last() + 1).toDp() }
    val fillHeight = fillBottom - fillTop
    assertTrue(bounds.height > rowHeight, "expected row to grow at 200% text, was ${bounds.height}")
    assertOn(4.dp, fillTop, "4 dp above fill")
    assertOn(bounds.height - 4.dp, fillBottom, "4 dp below fill")
    assertOn(wordsLineHeight + 20.dp, fillHeight, "fill keeps 10 dp above and below words line")
    assertOn(fillHeight + 8.dp, bounds.height, "row keeps 4 dp above and below fill")
  }

  @HeavyUi
  @Test
  fun aLongLabelStaysOneLineAndEllipsizesBeforeTheEndGutter() = runComposeUiTest {
    val longLabel = "A very long back destination title that would otherwise pass the end gutter"
    var themeGutter = 0.dp
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        themeGutter = GlorianaTheme.gutter
        Column(Modifier.width(phone).padding(horizontal = GlorianaTheme.gutter)) {
          BackButton(longLabel, onBack = {})
        }
      }
    }
    val bounds = onNodeWithText(longLabel).getBoundsInRoot()
    assertEquals(rowHeight, bounds.height)
    assertTrue(bounds.right <= phone - themeGutter + 1.dp, "back button ended at ${bounds.right}")
  }

  @HeavyUi
  @Test
  fun optionalDestinationOmitsLabelAndKeepsAccessibleBackName() = runComposeUiTest {
    var backed = false
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Box(Modifier.width(phone).padding(horizontal = gutter)) {
          BackButton(label = "   ", onBack = { backed = true })
        }
      }
    }
    val node = onNode(hasClickAction()).fetchSemanticsNode()
    assertEquals(listOf("Back"), node.config.getOrNull(SemanticsProperties.ContentDescription))
    assertEquals(null, node.config.getOrNull(SemanticsProperties.Text))
    onNode(hasClickAction()).performMouseInput { enter(center) }
    mainClock.advanceTimeBy(1500)
    onNodeWithText("Back").assertIsDisplayed()
    onNode(hasClickAction()).performMouseInput { exit() }
    onRoot().performTouchInput { click(Offset(with(density) { 20.dp.toPx() }, with(density) { 24.dp.toPx() })) }
    assertTrue(backed)
  }

  private fun PixelMap.at(x: Dp, y: Dp, density: Density): Color {
    val px = with(density) { x.toPx() }.roundToInt().coerceIn(0, width - 1)
    val py = with(density) { y.toPx() }.roundToInt().coerceIn(0, height - 1)
    return this[px, py]
  }

  private fun assertColorNear(expected: Color, actual: Color) {
    assertTrue(actual.near(expected), "expected $expected near $actual")
  }
}
