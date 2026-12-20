package dev.marzahn.gloriana.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.tappable
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val BOX_TAG = "state-box"
private const val FRAME_MILLIS = 16L
private const val SETTLE_MILLIS = 1_000L
private const val COLOR_TOLERANCE = 0.03f
private const val MID_EPSILON = 0.005f
private val RingCenterOffset = ElizabethTokens.focusOffset + ElizabethTokens.focusWidth / 2

private fun assertColorNear(expected: Color, actual: Color, label: String = "") {
  assertTrue(
    abs(expected.red - actual.red) <= COLOR_TOLERANCE &&
      abs(expected.green - actual.green) <= COLOR_TOLERANCE &&
      abs(expected.blue - actual.blue) <= COLOR_TOLERANCE,
    "$label expected=$expected actual=$actual",
  )
}

private fun channelDistance(a: Color, b: Color): Float =
  maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))

@OptIn(ExperimentalTestApi::class)
class GlorianaIndicationTest {
  @HeavyScreenshot
  @Test
  fun `hover focus and press lay content colour over fill with press winning and returning on release or cancel`() =
    runComposeUiTest {
      val source = MutableInteractionSource()
      val fill = LightLookColors.raised
      val content = LightLookColors.text
      val hoverAlpha = 0.14f
      val focusAlpha = 0.24f
      val pressAlpha = 0.36f
      setContent {
        val baseTokens = rememberDefaultLookTokens()
        val states = LookStates(
          disabledAlpha = baseTokens.states.disabledAlpha,
          disabledContainerAlpha = baseTokens.states.disabledContainerAlpha,
          stateLayerHover = hoverAlpha,
          stateLayerFocus = focusAlpha,
          stateLayerPressed = pressAlpha,
        )
        val tokens = baseTokens.copy(states = states)
        GlorianaTheme(WidthClass.Compact, tokens = tokens, dark = false, reducedMotion = true) {
          Box(Modifier.background(LightLookColors.canvas).padding(16.dp)) {
            CompositionLocalProvider(LocalContentColor provides content) {
              Box(
                Modifier
                  .size(48.dp)
                  .testTag(BOX_TAG)
                  .indication(source, GlorianaIndication(RectangleShape))
                  .background(fill),
              )
            }
          }
        }
      }
      val bounds = onNodeWithTag(BOX_TAG).fetchSemanticsNode().boundsInRoot
      val cx = ((bounds.left + bounds.right) / 2).toInt()
      val cy = ((bounds.top + bounds.bottom) / 2).toInt()

      fun centerPixel(): Color {
        waitForIdle()
        return onRoot().captureToImage().toPixelMap()[cx, cy]
      }

      assertColorNear(fill, centerPixel(), "rest")

      val hover = HoverInteraction.Enter()
      source.tryEmit(hover)
      assertColorNear(content.copy(alpha = hoverAlpha).compositeOver(fill), centerPixel(), "hover")

      val focus = FocusInteraction.Focus()
      source.tryEmit(focus)
      assertColorNear(content.copy(alpha = focusAlpha).compositeOver(fill), centerPixel(), "focus over hover")

      val press = PressInteraction.Press(Offset.Zero)
      source.tryEmit(press)
      assertColorNear(
        content.copy(alpha = pressAlpha).compositeOver(fill),
        centerPixel(),
        "press wins over focus and hover",
      )

      source.tryEmit(PressInteraction.Release(press))
      assertColorNear(content.copy(alpha = focusAlpha).compositeOver(fill), centerPixel(), "release returns to focus")

      source.tryEmit(FocusInteraction.Unfocus(focus))
      assertColorNear(content.copy(alpha = hoverAlpha).compositeOver(fill), centerPixel(), "unfocus returns to hover")

      val press2 = PressInteraction.Press(Offset.Zero)
      source.tryEmit(press2)
      assertColorNear(content.copy(alpha = pressAlpha).compositeOver(fill), centerPixel(), "second press")

      source.tryEmit(PressInteraction.Cancel(press2))
      assertColorNear(content.copy(alpha = hoverAlpha).compositeOver(fill), centerPixel(), "cancel returns to hover")

      source.tryEmit(HoverInteraction.Exit(hover))
      assertColorNear(fill, centerPixel(), "exit returns to rest")
    }

  @HeavyScreenshot
  @Test
  fun `a selected control takes the state layer in its own content colour and keeps its tint`() =
    runComposeUiTest {
      val source = MutableInteractionSource()
      var selected by mutableStateOf(false)
      setContent {
        GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = true) {
          val colors = GlorianaTheme.colors
          val fill = if (selected) colors.accentSoft else colors.raised
          val content = if (selected) colors.accentText else colors.text
          Box(Modifier.background(colors.canvas).padding(16.dp)) {
            CompositionLocalProvider(LocalContentColor provides content) {
              Box(
                Modifier
                  .size(48.dp)
                  .testTag(BOX_TAG)
                  .indication(source, GlorianaIndication(RectangleShape))
                  .background(fill),
              )
            }
          }
        }
      }
      val bounds = onNodeWithTag(BOX_TAG).fetchSemanticsNode().boundsInRoot
      val cx = ((bounds.left + bounds.right) / 2).toInt()
      val cy = ((bounds.top + bounds.bottom) / 2).toInt()

      val hover = HoverInteraction.Enter()
      source.tryEmit(hover)
      waitForIdle()
      val unselectedExpected =
        LightLookColors.text.copy(alpha = ElizabethTokens.stateLayerHover).compositeOver(LightLookColors.raised)
      assertColorNear(unselectedExpected, onRoot().captureToImage().toPixelMap()[cx, cy], "unselected hover")

      selected = true
      waitForIdle()
      val selectedExpected = LightLookColors.accentText
        .copy(alpha = ElizabethTokens.stateLayerHover)
        .compositeOver(LightLookColors.accentSoft)
      assertColorNear(selectedExpected, onRoot().captureToImage().toPixelMap()[cx, cy], "selected hover keeps tint")
    }

  @HeavyScreenshot
  @Test
  fun `keyboard focus shows the outline at once and keeps it through press and selection`() =
    runComposeUiTest {
      mainClock.autoAdvance = false
      val source = MutableInteractionSource()
      var selected by mutableStateOf(false)
      setContent {
        GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = false) {
          val colors = GlorianaTheme.colors
          val fill = if (selected) colors.accentSoft else colors.raised
          val content = if (selected) colors.accentText else colors.text
          Box(Modifier.background(colors.canvas).padding(16.dp)) {
            CompositionLocalProvider(LocalContentColor provides content) {
              Box(
                Modifier
                  .size(48.dp)
                  .testTag(BOX_TAG)
                  .indication(source, GlorianaIndication(RectangleShape))
                  .background(fill),
              )
            }
          }
        }
      }
      mainClock.advanceTimeBy(FRAME_MILLIS)
      val bounds = onNodeWithTag(BOX_TAG).fetchSemanticsNode().boundsInRoot
      val ringOffsetPx = with(density) { RingCenterOffset.toPx() }
      val ringX = ((bounds.left + bounds.right) / 2).toInt()
      val ringY = (bounds.top - ringOffsetPx).toInt()

      fun ringPixel(): Color = onRoot().captureToImage().toPixelMap()[ringX, ringY]

      assertColorNear(LightLookColors.canvas, ringPixel(), "rest has no outline")

      val focus = FocusInteraction.Focus()
      source.tryEmit(focus)
      mainClock.advanceTimeBy(FRAME_MILLIS)
      assertColorNear(LightLookColors.accent, ringPixel(), "outline appears at once on focus")

      val press = PressInteraction.Press(Offset.Zero)
      source.tryEmit(press)
      mainClock.advanceTimeBy(FRAME_MILLIS * 4)
      assertColorNear(LightLookColors.accent, ringPixel(), "outline stays through press")

      selected = true
      mainClock.advanceTimeBy(FRAME_MILLIS * 4)
      assertColorNear(LightLookColors.accent, ringPixel(), "outline stays through selection")
    }

  @HeavyScreenshot
  @Test
  fun `inverse focus outline uses inverse accent`() = runComposeUiTest {
    val source = MutableInteractionSource()
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = true) {
        val colors = GlorianaTheme.colors
        Box(Modifier.background(colors.inverse).padding(16.dp)) {
          Box(
            Modifier
              .size(48.dp)
              .testTag(BOX_TAG)
              .focusRing(source, RectangleShape, onInverse = true)
              .background(colors.inverse),
          )
        }
      }
    }
    val bounds = onNodeWithTag(BOX_TAG).fetchSemanticsNode().boundsInRoot
    val ringX = ((bounds.left + bounds.right) / 2).toInt()
    val ringY = (bounds.top - with(density) { RingCenterOffset.toPx() }).toInt()

    source.tryEmit(FocusInteraction.Focus())
    waitForIdle()
    assertColorNear(LightLookColors.inverseAccent, onRoot().captureToImage().toPixelMap()[ringX, ringY], "inverse ring")
  }

  @HeavyScreenshot
  @Test
  fun `layer and outline removal animate on effects fast and stand still with reduced motion`() {
    fun runTransition(reducedMotion: Boolean): Pair<Color, Color> {
      var midHover = Color.Unspecified
      var midUnfocus = Color.Unspecified
      runComposeUiTest {
        mainClock.autoAdvance = false
        val source = MutableInteractionSource()
        setContent {
          GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = reducedMotion) {
            val colors = GlorianaTheme.colors
            Box(Modifier.background(colors.canvas).padding(16.dp)) {
              CompositionLocalProvider(LocalContentColor provides colors.text) {
                Box(
                  Modifier
                    .size(48.dp)
                    .testTag(BOX_TAG)
                    .indication(source, GlorianaIndication(RectangleShape))
                    .background(colors.raised),
                )
              }
            }
          }
        }
        mainClock.advanceTimeBy(FRAME_MILLIS)
        val bounds = onNodeWithTag(BOX_TAG).fetchSemanticsNode().boundsInRoot
        val cx = ((bounds.left + bounds.right) / 2).toInt()
        val cy = ((bounds.top + bounds.bottom) / 2).toInt()
        val ringY = (bounds.top - with(density) { RingCenterOffset.toPx() }).toInt()

        val hover = HoverInteraction.Enter()
        source.tryEmit(hover)
        repeat(2) { mainClock.advanceTimeBy(FRAME_MILLIS) }
        midHover = onRoot().captureToImage().toPixelMap()[cx, cy]

        val focus = FocusInteraction.Focus()
        source.tryEmit(focus)
        mainClock.advanceTimeBy(FRAME_MILLIS)
        source.tryEmit(FocusInteraction.Unfocus(focus))
        repeat(2) { mainClock.advanceTimeBy(FRAME_MILLIS) }
        midUnfocus = onRoot().captureToImage().toPixelMap()[cx, ringY]

        mainClock.advanceTimeBy(SETTLE_MILLIS)
        assertColorNear(LightLookColors.canvas, onRoot().captureToImage().toPixelMap()[cx, ringY], "outline settled")
      }
      return midHover to midUnfocus
    }

    val rest = LightLookColors.raised
    val fullHover = LightLookColors.text.copy(alpha = ElizabethTokens.stateLayerHover).compositeOver(rest)
    val (animatedHover, animatedUnfocus) = runTransition(reducedMotion = false)
    assertTrue(
      channelDistance(animatedHover, rest) > MID_EPSILON && channelDistance(animatedHover, fullHover) > MID_EPSILON,
      "hover layer should animate mid-transition: $animatedHover between $rest and $fullHover",
    )
    assertTrue(
      channelDistance(animatedUnfocus, LightLookColors.accent) > MID_EPSILON &&
        channelDistance(animatedUnfocus, LightLookColors.canvas) > MID_EPSILON,
      "focus outline removal should animate mid-transition: $animatedUnfocus",
    )

    val (reducedHover, reducedUnfocus) = runTransition(reducedMotion = true)
    assertColorNear(fullHover, reducedHover, "reduced motion snaps layer")
    assertColorNear(LightLookColors.canvas, reducedUnfocus, "reduced motion snaps outline removal")
  }

  @HeavyScreenshot
  @Test
  fun `a dark-mode tappable without LocalContentColor draws the state layer in dark text`() = runComposeUiTest {
    val source = MutableInteractionSource()
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = true, reducedMotion = true) {
        val colors = GlorianaTheme.colors
        Box(Modifier.background(colors.canvas).padding(16.dp)) {
          Box(
            Modifier
              .size(48.dp)
              .testTag(BOX_TAG)
              .tappable(RectangleShape, interactionSource = source) {}
              .background(colors.raised),
          )
        }
      }
    }
    val bounds = onNodeWithTag(BOX_TAG).fetchSemanticsNode().boundsInRoot
    val cx = ((bounds.left + bounds.right) / 2).toInt()
    val cy = ((bounds.top + bounds.bottom) / 2).toInt()

    source.tryEmit(HoverInteraction.Enter())
    waitForIdle()
    val expected = DarkLookColors.text
      .copy(alpha = ElizabethTokens.stateLayerHover)
      .compositeOver(DarkLookColors.raised)
    assertColorNear(expected, onRoot().captureToImage().toPixelMap()[cx, cy], "dark tappable hover uses dark text")
  }

  @HeavyUi
  @Test
  fun `selection colour animates on effects fast and snaps under reduced motion`() {
    fun sampleMidColor(reducedMotion: Boolean): Color {
      lateinit var colorState: androidx.compose.runtime.State<Color>
      runComposeUiTest {
        mainClock.autoAdvance = false
        var selected by mutableStateOf(false)
        setContent {
          GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = reducedMotion) {
            val colors = GlorianaTheme.colors
            colorState = animateLookColor(if (selected) colors.accentSoft else colors.raised)
          }
        }
        mainClock.advanceTimeBy(FRAME_MILLIS)
        selected = true
        repeat(3) { mainClock.advanceTimeBy(FRAME_MILLIS) }
      }
      return colorState.value
    }

    val animated = sampleMidColor(reducedMotion = false)
    assertTrue(
      channelDistance(animated, LightLookColors.raised) > MID_EPSILON &&
        channelDistance(animated, LightLookColors.accentSoft) > MID_EPSILON,
      "selection colour should be mid-animation: $animated",
    )
    assertEquals(LightLookColors.accentSoft, sampleMidColor(reducedMotion = true))
  }
}
