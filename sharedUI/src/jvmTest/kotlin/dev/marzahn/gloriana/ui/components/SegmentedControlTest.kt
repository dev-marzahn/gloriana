package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val PhoneColumn = 379.dp
private const val MID_SLIDE_MILLIS = 60L
private const val SETTLE_MILLIS = 1_000L

@OptIn(ExperimentalTestApi::class)
class SegmentedControlTest {
  private val segments = (1..8).map { Segment(it, "Segment number $it") }
  private val kinds = listOf("Characters", "Personas", "Lorebooks", "Presets").map { Segment(it, it) }

  @HeavyUi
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

  @HeavyUi
  @Test
  fun labelsThatFitSpreadTheTrackAcrossTheColumn() = runComposeUiTest {
    showFillingWhereItFits(kinds)

    val track = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).getBoundsInRoot()
    val column = onRoot().getBoundsInRoot()
    assertEquals(track.left - column.left, column.right - track.right)
    assertEquals(0f, trackScroll().maxValue())
  }

  @HeavyUi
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
  fun scrollTargetForSpanShowsDesiredRangeAndMovesOnlyWhenNeeded() {
    fun target(start: Int, end: Int, scroll: Int, first: Boolean = false, last: Boolean = false): Int? {
      val contentWidth = 500
      val viewportWidth = 350
      val peekPx = 32
      val desiredStart = if (first) 0 else (start - peekPx).coerceAtLeast(0)
      val desiredEnd = if (last) contentWidth else (end + peekPx).coerceAtMost(contentWidth)
      return scrollTargetForSpan(
        desired = HorizontalSpan(desiredStart, desiredEnd - desiredStart),
        segment = HorizontalSpan(start, end - start),
        viewport = HorizontalSpan(scroll, viewportWidth),
        maxScroll = contentWidth - viewportWidth,
      )
    }

    assertNull(target(3, 103, scroll = 0, first = true))
    assertEquals(0, target(3, 103, scroll = 150, first = true))
    assertNull(target(103, 203, scroll = 0))
    assertEquals(85, target(303, 403, scroll = 0))
    assertEquals(150, target(403, 497, scroll = 85, last = true))
    assertNull(target(303, 403, scroll = 150))
    assertEquals(71, target(103, 203, scroll = 150))
  }

  @HeavyUi
  @Test
  fun switchingTabsSlidesOnePillAndKeepsTrackColourSteady() =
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

      val track = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).getBoundsInRoot()
      val trackX = (track.left.value + 1f).roundToInt()
      val trackY = ((track.top.value + track.bottom.value) / 2f).roundToInt()
      val firstBounds = tabBounds("Trending 24 hours")
      val secondBounds = tabBounds("Trending this week")
      val scanY = ((firstBounds.top.value + firstBounds.bottom.value) / 2f).roundToInt()

      fun pillHorizontalSpan(): IntRange {
        val pixels = onRoot().captureToImage().toPixelMap()
        assertTrue(
          pixels[trackX, trackY].isCloseTo(colors.surface2),
          "Track colour changed from ${colors.surface2} to ${pixels[trackX, trackY]}",
        )
        val raisedXs = (track.left.value.roundToInt() until track.right.value.roundToInt()).filter { x ->
          pixels[x, scanY].isCloseTo(colors.raised)
        }
        assertTrue(raisedXs.isNotEmpty(), "Expected a visible raised pill at y=$scanY")
        return raisedXs.first()..raisedXs.last()
      }

      val initialSpan = pillHorizontalSpan()
      assertTrue(initialSpan.first <= firstBounds.left.value.roundToInt() + 4)
      assertTrue(initialSpan.last <= firstBounds.right.value.roundToInt() + 2)

      mainClock.autoAdvance = false
      selected = "b"
      mainClock.advanceTimeBy(MID_SLIDE_MILLIS)
      val midSpan = pillHorizontalSpan()
      assertTrue(
        midSpan.first > initialSpan.first + 5 && midSpan.first < secondBounds.left.value.roundToInt() - 5,
        "Expected pill mid-slide between ${initialSpan.first} and ${secondBounds.left.value}, got $midSpan",
      )

      mainClock.advanceTimeBy(SETTLE_MILLIS)
      val landedSpan = pillHorizontalSpan()
      assertTrue(
        abs(landedSpan.first - secondBounds.left.value.roundToInt()) <= 4,
        "Expected pill to land on second tab ${secondBounds.left.value}, got $landedSpan",
      )
      assertTrue(
        abs(landedSpan.last - secondBounds.right.value.roundToInt()) <= 4,
        "Expected pill right edge to land at ${secondBounds.right.value}, got $landedSpan",
      )
    }

  @HeavyUi
  @Test
  fun scrollingSwitchMovesStripAndRetargetsMidSlide() = runComposeUiTest {
    val scroll = ScrollState(0)
    var selected by mutableIntStateOf(1)
    setContent {
      GlorianaTheme(WidthClass.of(300.dp)) {
        Box(Modifier.width(300.dp)) {
          SegmentedControl(segments, selected = selected, onSelect = { selected = it }, scrollState = scroll)
        }
      }
    }
    waitForIdle()
    assertEquals(0, scroll.value)
    assertTrue(scroll.maxValue > 0)

    mainClock.autoAdvance = false
    selected = 8
    mainClock.advanceTimeBy(MID_SLIDE_MILLIS)
    val midScroll = scroll.value
    assertTrue(
      midScroll in 1 until scroll.maxValue,
      "Expected scroll mid-slide, got $midScroll / ${scroll.maxValue}",
    )

    selected = 1
    mainClock.advanceTimeBy(MID_SLIDE_MILLIS * 3)
    assertTrue(
      scroll.value < midScroll,
      "Expected retargeted scroll to move back toward start from $midScroll, got ${scroll.value}",
    )

    mainClock.advanceTimeBy(SETTLE_MILLIS)
    assertEquals(0, scroll.value)
  }

  @HeavyUi
  @Test
  fun reducedMotionSwitchesInstantlyAndKeepsSameEndPosition() {
    data class SwitchResult(
      val scrollAfterLast: Int,
      val spanAfterLast: IntRange,
      val scrollAfterPrev: Int,
      val spanAfterPrev: IntRange,
    )

    fun runSequence(reducedMotion: Boolean): SwitchResult {
      lateinit var result: SwitchResult
      runSkikoComposeUiTest(Size(300f, 120f), Density(1f)) {
        val scroll = ScrollState(0)
        var selected by mutableIntStateOf(1)
        lateinit var colors: LookColors
        setContent {
          GlorianaTheme(WidthClass.of(300.dp), reducedMotion = reducedMotion) {
            colors = GlorianaTheme.colors
            Box(Modifier.width(300.dp)) {
              SegmentedControl(segments, selected = selected, onSelect = { selected = it }, scrollState = scroll)
            }
          }
        }
        waitForIdle()
        assertEquals(0, scroll.value)
        assertTrue(scroll.maxValue > 0)

        fun pillSpanOn(label: String): IntRange {
          val bounds = tabBounds(label)
          val scanY = ((bounds.top.value + bounds.bottom.value) / 2f).roundToInt()
          val pixels = onRoot().captureToImage().toPixelMap()
          val raisedXs = (0 until pixels.width).filter { x -> pixels[x, scanY].isCloseTo(colors.raised) }
          assertTrue(raisedXs.isNotEmpty(), "Expected raised pill on $label")
          return raisedXs.first()..raisedXs.last()
        }

        mainClock.autoAdvance = false
        selected = 8
        if (reducedMotion) {
          mainClock.advanceTimeByFrame()
          mainClock.advanceTimeByFrame()
        } else {
          mainClock.advanceTimeBy(SETTLE_MILLIS)
        }
        val scrollAfterLast = scroll.value
        val spanAfterLast = pillSpanOn("Segment number 8")

        selected = 7
        if (reducedMotion) {
          mainClock.advanceTimeByFrame()
          mainClock.advanceTimeByFrame()
        } else {
          mainClock.advanceTimeBy(SETTLE_MILLIS)
        }
        result = SwitchResult(scrollAfterLast, spanAfterLast, scroll.value, pillSpanOn("Segment number 7"))
      }
      return result
    }

    val animated = runSequence(reducedMotion = false)
    val reduced = runSequence(reducedMotion = true)
    assertEquals(animated.scrollAfterLast, reduced.scrollAfterLast)
    assertEquals(animated.spanAfterLast, reduced.spanAfterLast)
    assertEquals(animated.scrollAfterPrev, reduced.scrollAfterPrev)
    assertEquals(animated.spanAfterPrev, reduced.spanAfterPrev)
  }

  @HeavyUi
  @Test
  fun firstShowHasChosenSegmentAndPillInPlaceOnFirstFrame() =
    runSkikoComposeUiTest(Size(300f, 120f), Density(1f)) {
      val scroll = ScrollState(0)
      lateinit var colors: LookColors
      mainClock.autoAdvance = false
      setContent {
        GlorianaTheme(WidthClass.of(300.dp)) {
          colors = GlorianaTheme.colors
          Box(Modifier.width(300.dp)) {
            SegmentedControl(segments, selected = 8, onSelect = {}, scrollState = scroll)
          }
        }
      }
      mainClock.advanceTimeByFrame()
      assertEquals(scroll.maxValue, scroll.value)
      val lastBounds = tabBounds("Segment number 8")
      val scanY = ((lastBounds.top.value + lastBounds.bottom.value) / 2f).roundToInt()
      val probeX = (lastBounds.left.value + 4f).roundToInt()
      val pixels = onRoot().captureToImage().toPixelMap()
      assertTrue(
        pixels[probeX, scanY].isCloseTo(colors.raised),
        "Expected pill on segment 8 on first frame, got ${pixels[probeX, scanY]}",
      )
    }

  @HeavyUi
  @Test
  fun activeTabHeightMatchesCatalogueTargetOnCompactAndExpanded() =
    runSkikoComposeUiTest(Size(400f, 120f), Density(1f)) {
      val tabs = listOf(Segment("a", "Characters"), Segment("b", "Personas"))
      var widthClass by mutableStateOf(WidthClass.Compact)
      lateinit var colors: LookColors
      setContent {
        GlorianaTheme(widthClass) {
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
          pixels[probeX, y].isCloseTo(colors.scheme.containerBright)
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

  @HeavyUi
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
          val xs = (0 until pixels.width).filter { x -> pixels[x, notchY].isCloseTo(colors.accent) }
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

  @HeavyUi
  @Test
  fun indicatorCornersTightenOnPressAndDoNotStickWhenSegmentLeavesMidPress() =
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
        val cornerY = (bounds.top.value + 1f).roundToInt()
        val pixel = onRoot().captureToImage().toPixelMap()[cornerX, cornerY]
        return !pixel.isCloseTo(colors.scheme.containerHigh)
      }

      assertTrue(!indicatorCornerIsTight("Third"), "Expected 8 dp corner at rest (track visible at +1,+1)")

      onNode(hasText("Third") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        .performTouchInput { down(center) }
      waitForIdle()
      assertTrue(indicatorCornerIsTight("Third"), "Expected 4 dp tight corner while pressed")

      tabs = listOf(Segment("a", "First"), Segment("b", "Second"))
      waitForIdle()
      tabs = listOf(Segment("a", "First"), Segment("b", "Second"), Segment("c", "Third"))
      waitForIdle()
      assertTrue(
        !indicatorCornerIsTight("Third"),
        "Expected indicator corner to return to 8 dp at rest after segment left composition mid-press",
      )
    }

  @HeavyUi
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

      val secondTab = onNode(hasText("Second") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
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
        hoveredPixel.isCloseTo(expectedHover),
        "Expected hover state layer $expectedHover on inactive segment, got $hoveredPixel",
      )

      secondTab.requestFocus()
      waitForIdle()
      val ringY = (bounds.top.value - ElizabethTokens.focusOffset.value - ElizabethTokens.focusWidth.value / 2f)
        .roundToInt()
      val ringPixel = onRoot().captureToImage().toPixelMap()[probeX, ringY]
      assertTrue(
        ringPixel.isCloseTo(colors.accent),
        "Expected accent focus ring above focused segment at ($probeX,$ringY), got $ringPixel",
      )
    }

  @HeavyUi
  @Test
  fun shrinkingViewportBringsChosenSegmentBackIntoView() = runComposeUiTest {
    val scroll = ScrollState(0)
    var stripWidth by mutableStateOf(600.dp)
    setContent {
      GlorianaTheme(WidthClass.of(300.dp)) {
        Box(Modifier.width(stripWidth)) {
          SegmentedControl(segments, selected = 8, onSelect = {}, scrollState = scroll)
        }
      }
    }
    waitForIdle()
    val wideScroll = scroll.value

    stripWidth = 300.dp
    waitForIdle()
    assertTrue(scroll.maxValue > wideScroll, "Expected narrower viewport to need more scroll")
    assertEquals(scroll.maxValue, scroll.value)
  }

  @HeavyUi
  @Test
  fun relayoutMidSlideCompletesScrollToChosenSegment() = runComposeUiTest {
    val scroll = ScrollState(0)
    var selected by mutableIntStateOf(1)
    var stripWidth by mutableStateOf(300.dp)
    setContent {
      GlorianaTheme(WidthClass.of(300.dp)) {
        Box(Modifier.width(stripWidth)) {
          SegmentedControl(segments, selected = selected, onSelect = { selected = it }, scrollState = scroll)
        }
      }
    }
    waitForIdle()
    assertEquals(0, scroll.value)

    mainClock.autoAdvance = false
    selected = 8
    mainClock.advanceTimeBy(MID_SLIDE_MILLIS)
    assertTrue(scroll.value in 1 until scroll.maxValue)

    stripWidth = 280.dp
    mainClock.advanceTimeBy(SETTLE_MILLIS)
    waitForIdle()
    assertEquals(scroll.maxValue, scroll.value)
  }

  @HeavyUi
  @Test
  fun edgePaddingStartsAndEndsTrackAtInsetWhileScrollingToTheEdge() = runComposeUiTest {
    val scroll = ScrollState(0)
    val edgePadding = 16.dp
    var selected by mutableIntStateOf(1)
    setContent {
      GlorianaTheme(WidthClass.of(300.dp)) {
        Box(Modifier.width(300.dp)) {
          SegmentedControl(
            segments = segments,
            selected = selected,
            onSelect = { selected = it },
            width = SegmentWidth.FillingWhereItFits,
            scrollState = scroll,
            edgePadding = edgePadding,
          )
        }
      }
    }
    waitForIdle()

    val viewport = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
      .getBoundsInRoot()
    val startTrack = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).getBoundsInRoot()
    assertEquals(0.dp, viewport.left)
    assertEquals(300.dp, viewport.right)
    assertEquals(edgePadding, startTrack.left - viewport.left)
    assertEquals(viewport.right, startTrack.right)
    assertTrue(scroll.maxValue > 0)

    selected = 8
    waitForIdle()

    val endTrack = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).getBoundsInRoot()
    assertEquals(scroll.maxValue, scroll.value)
    assertEquals(viewport.left, endTrack.left)
    assertEquals(edgePadding, viewport.right - endTrack.right)
  }

  @HeavyUi
  @Test
  fun fitIsJudgedBetweenTheEdgePaddingsNotTheFullSpan() = runComposeUiTest {
    val unpaddedScroll = ScrollState(0)
    val paddedScroll = ScrollState(0)
    val edgePadding = 60.dp
    val tight = listOf("Alpha one", "Beta two", "Gamma three").map { Segment(it, it) }
    setContent {
      GlorianaTheme(WidthClass.of(300.dp)) {
        Column(Modifier.width(300.dp)) {
          SegmentedControl(
            segments = tight,
            selected = tight.first().value,
            onSelect = {},
            width = SegmentWidth.FillingWhereItFits,
            scrollState = unpaddedScroll,
            edgePadding = 0.dp,
          )
          SegmentedControl(
            segments = tight,
            selected = tight.first().value,
            onSelect = {},
            width = SegmentWidth.FillingWhereItFits,
            scrollState = paddedScroll,
            edgePadding = edgePadding,
          )
        }
      }
    }
    waitForIdle()

    assertEquals(0, unpaddedScroll.maxValue)
    assertTrue(paddedScroll.maxValue > 0)
  }

  @HeavyUi
  @Test
  fun edgePaddedControlThatFitsFillsBetweenTheInsetsWithoutScrolling() = runComposeUiTest {
    val scroll = ScrollState(0)
    val edgePadding = 16.dp
    val short = listOf("One", "Two").map { Segment(it, it) }
    setContent {
      GlorianaTheme(WidthClass.of(300.dp)) {
        Box(Modifier.width(300.dp)) {
          SegmentedControl(
            segments = short,
            selected = short.first().value,
            onSelect = {},
            width = SegmentWidth.FillingWhereItFits,
            scrollState = scroll,
            edgePadding = edgePadding,
          )
        }
      }
    }
    waitForIdle()

    val viewport = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
      .getBoundsInRoot()
    val track = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).getBoundsInRoot()
    assertEquals(0, scroll.maxValue)
    assertEquals(edgePadding, track.left - viewport.left)
    assertEquals(edgePadding, viewport.right - track.right)
  }

  private fun ComposeUiTest.tabBounds(label: String) =
    onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).getBoundsInRoot()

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

  private fun ComposeUiTest.trackScroll() = assertNotNull(
    onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
      .fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange),
  )
}
