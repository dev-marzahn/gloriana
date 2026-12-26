package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.testing.allRenderedTexts
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.hasUnheardCopy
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

  @HeavyScreenshot
  @Test
  fun withoutADestinationThePressedFillIsAsWideAsHighAndCentredOnTheArrow() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.testTag("page").width(phone).background(canvas).padding(horizontal = gutter)) {
          BackButton(label = null, onBack = {})
        }
      }
    }
    val page = onNodeWithTag("page")
    val arrow = page.captureToImage().toPixelMap().inkBefore(phone, density)
    val arrowX = (arrow.left + arrow.right) / 2
    val arrowY = (arrow.top + arrow.bottom) / 2

    page.performTouchInput { down(Offset(with(density) { arrowX.toPx() }, with(density) { arrowY.toPx() })) }
    mainClock.advanceTimeBy(500)
    val pressedFill = LightLookColors.text.copy(alpha = ElizabethTokens.stateLayerPressed).compositeOver(canvas)
    val fill = page.captureToImage().toPixelMap().extentOf(pressedFill, arrowX, arrowY, density)

    assertOn(fill.height, fill.width, "the fill's width")
    assertOn(arrowX, (fill.left + fill.right) / 2, "the fill's centre")
    assertOn(gutter, arrow.left, "the arrow's start")
  }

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
    val words = onNode(hasUnheardCopy(label), useUnmergedTree = true).getBoundsInRoot()
    val wordsX = (words.left + words.right) / 2
    val midY = bounds.height / 2

    val atRest = onRoot().captureToImage().toPixelMap()
    val arrow = atRest.inkBefore(words.left, density)
    val arrowAndWords = words.copy(
      left = arrow.left,
      top = minOf(arrow.top, words.top),
      bottom = maxOf(arrow.bottom, words.bottom),
    )

    val pressedFill = LightLookColors.text.copy(alpha = ElizabethTokens.stateLayerPressed).compositeOver(canvas)
    val hoveredFill = LightLookColors.text.copy(alpha = ElizabethTokens.stateLayerHover).compositeOver(canvas)

    runOnIdle { inputModeManager.requestInputMode(InputMode.Touch) }
    onRoot().performTouchInput { down(Offset(with(density) { wordsX.toPx() }, with(density) { midY.toPx() })) }
    mainClock.advanceTimeBy(500)
    val fill = onRoot().captureToImage().toPixelMap().extentOf(pressedFill, wordsX, midY, density)
    assertSurrounds(fill, arrowAndWords, "the pressed fill")
    assertTrue(
      fill.left > bounds.left && fill.top > bounds.top && fill.bottom < bounds.bottom,
      "the pressed fill $fill leaves no canvas around it in the target $bounds",
    )
    val fillStartSampleX = (fill.left + arrow.left) / 2
    val fillEndSampleX = (words.right + fill.right) / 2
    assertColorNear(canvas, atRest.at(fillStartSampleX, midY, density))
    assertColorNear(canvas, atRest.at(fillEndSampleX, midY, density))
    onRoot().performTouchInput { up() }
    mainClock.advanceTimeBy(500)
    val afterRelease = onRoot().captureToImage().toPixelMap()
    assertColorNear(canvas, afterRelease.at(fillStartSampleX, midY, density))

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
    assertSurrounds(focused.extentOf(LightLookColors.accent, wordsX, midY, density), arrowAndWords, "the focus ring")
  }

  private fun assertSurrounds(outer: DpRect, content: DpRect, what: String) = assertTrue(
    outer.left < content.left && outer.top < content.top &&
      outer.right > content.right && outer.bottom > content.bottom,
    "$what $outer cuts into the arrow and words $content",
  )

  private fun PixelMap.extentOf(color: Color, x: Dp, y: Dp, density: Density): DpRect = with(density) {
    val columns = (0 until width).filter { this@extentOf[it, y.roundToPx()].near(color) }
    val rows = (0 until height).filter { this@extentOf[x.roundToPx(), it].near(color) }
    assertTrue(columns.isNotEmpty() && rows.isNotEmpty(), "no $color across $x, $y")
    DpRect(columns.first().toDp(), rows.first().toDp(), (columns.last() + 1).toDp(), (rows.last() + 1).toDp())
  }

  private fun PixelMap.inkBefore(end: Dp, density: Density): DpRect = with(density) {
    val columns = inkedColumns().filter { it < end.roundToPx() }
    val rows = (0 until height).filter { y -> columns.any { x -> isInked(x, y) } }
    assertTrue(columns.isNotEmpty(), "no ink before $end")
    DpRect(columns.first().toDp(), rows.first().toDp(), (columns.last() + 1).toDp(), (rows.last() + 1).toDp())
  }

  private fun PixelMap.inkedColumns(): List<Int> =
    (0 until width).filter { x -> (0 until height).any { y -> isInked(x, y) } }

  private fun PixelMap.isInked(x: Int, y: Int): Boolean = !this[x, y].near(LightLookColors.canvas)

  @HeavyUi
  @Test
  fun tappingAnywhereInTheTargetGoesBackAndPastTheEndDoesNot() = runComposeUiTest {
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

    val midY = bounds.height / 2
    assertTrue(bounds.height >= PlatformMinimumTouchTarget, "the target $bounds is too small to touch")

    val insidePoints = listOf(
      2.dp to 2.dp,
      20.dp to midY,
      wordsX to 2.dp,
      wordsX to midY,
      wordsX to bounds.bottom - 2.dp,
      (bounds.right - 2.dp) to midY,
    )
    insidePoints.forEachIndexed { index, (x, y) ->
      onRoot().performTouchInput { click(Offset(with(density) { x.toPx() }, with(density) { y.toPx() })) }
      assertEquals(index + 1, taps, "tap at ($x, $y) should go back")
    }

    listOf(bounds.right + 4.dp, 300.dp).forEach { x ->
      onRoot().performTouchInput { click(Offset(with(density) { x.toPx() }, with(density) { midY.toPx() })) }
    }
    assertEquals(insidePoints.size, taps)
  }

  @HeavyUi
  @Test
  fun aScreenReaderHearsWhereTheButtonLeadsAndNeitherTheArrowNorTheWords() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) { BackButton(label, onBack = {}) }
    }
    assertHeardOnlyAs("Back to $label")
  }

  @HeavyUi
  @Test
  fun aBackButtonWhoseWordsNameNoPlaceIsHeardByItsOwnWords() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) { BackButton("Back", onBack = {}, spokenLabel = "Back") }
    }
    assertHeardOnlyAs("Back")
  }

  private fun ComposeUiTest.assertHeardOnlyAs(spoken: String) {
    val button = onNode(hasClickAction()).fetchSemanticsNode().config
    assertEquals(Role.Button, button.getOrNull(SemanticsProperties.Role))
    val descriptions = onAllNodes(
      SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription),
      useUnmergedTree = true,
    ).fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription] }
    assertEquals(listOf(listOf(spoken)), descriptions)
    assertEquals(emptyList(), allRenderedTexts())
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
            val pixels = onRoot().captureToImage().toPixelMap()
            val inked = pixels.inkedColumns()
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
  fun atLargeTextThePressedFillClearsTheWordsAndSitsMidwayInTheRow() = runComposeUiTest {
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
    assertTrue(fillHeight > wordsLineHeight, "the fill $fillHeight cuts into the words' line $wordsLineHeight")
    assertTrue(fillTop > 0.dp, "the fill reaches the top of the row")
    assertOn(fillTop, bounds.height - fillBottom, "the room below the fill")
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
          Text(
            longLabel,
            Modifier.wrapContentWidth(unbounded = true).testTag("uncut-line"),
            style = GlorianaTheme.type.material.labelLarge,
            maxLines = 1,
          )
        }
      }
    }
    val bounds = onNode(hasClickAction()).getBoundsInRoot()
    val words = onNode(hasUnheardCopy(longLabel), useUnmergedTree = true).getUnclippedBoundsInRoot()
    val uncutLine = onNodeWithTag("uncut-line").getUnclippedBoundsInRoot()
    assertOn(uncutLine.height, words.height, "the words' one line")
    assertTrue(words.width < uncutLine.width, "the label is not long enough to be cut")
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
