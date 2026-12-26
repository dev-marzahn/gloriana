package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.assertColorNear
import dev.marzahn.gloriana.ui.testing.channelDistance
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.DisabledControlColors
import dev.marzahn.gloriana.ui.theme.FocusRingCenterOffset
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.disabledControlColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val CONTROL_TAG = "shared-control"
private const val FRAME_MILLIS = 16L
private const val MID_EPSILON = 0.005f
private const val LABEL_TAG = "busy-label"
private const val SLOT_TAG = "busy-slot"

private data class BusyFrame(val control: Rect, val label: Rect, val labelColor: Color, val slotColor: Color)

private class BusySample(val resting: BusyFrame, val fading: BusyFrame, val settled: BusyFrame)

@Composable
private fun BusyContentFixture(busy: Boolean, reducedMotion: Boolean) {
  GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = reducedMotion) {
    val colors = GlorianaTheme.colors
    Box(Modifier.background(colors.canvas).padding(16.dp)) {
      CompositionLocalProvider(LocalContentColor provides colors.accent) {
        Box(Modifier.testTag(CONTROL_TAG)) {
          BusyContent(
            busy,
            spacing = 8.dp,
            trailing = { Box(Modifier.size(18.dp).testTag(SLOT_TAG).background(colors.danger)) },
          ) {
            Box(Modifier.size(40.dp, 16.dp).testTag(LABEL_TAG).background(colors.text))
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.busyFrame(): BusyFrame {
  fun boundsOf(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
  val pixels = onRoot().captureToImage().toPixelMap()
  fun colorAt(point: Offset) = pixels[point.x.toInt(), point.y.toInt()]
  val label = boundsOf(LABEL_TAG)
  return BusyFrame(boundsOf(CONTROL_TAG), label, colorAt(label.center), colorAt(boundsOf(SLOT_TAG).center))
}

@OptIn(ExperimentalTestApi::class)
private fun sampleBusyContent(reducedMotion: Boolean): BusySample {
  lateinit var sample: BusySample
  runComposeUiTest {
    mainClock.autoAdvance = false
    var busy by mutableStateOf(false)
    setContent { BusyContentFixture(busy, reducedMotion) }
    mainClock.advanceTimeBy(FRAME_MILLIS)
    val resting = busyFrame()
    busy = true
    repeat(3) { mainClock.advanceTimeBy(FRAME_MILLIS) }
    val fading = busyFrame()
    mainClock.advanceTimeBy(1_000L)
    sample = BusySample(resting, fading, settled = busyFrame())
  }
  return sample
}

@OptIn(ExperimentalTestApi::class)
class ControlFrameTest {
  @HeavyUi
  @Test
  fun `disabledControlColors splits container and edge at disabledContainerAlpha and content at disabledAlpha`() =
    runComposeUiTest {
      lateinit var filled: DisabledControlColors
      lateinit var outlined: DisabledControlColors
      lateinit var textOnly: DisabledControlColors
      lateinit var darkFilled: DisabledControlColors
      setContent {
        GlorianaTheme(WidthClass.Compact, dark = false) {
          filled = disabledControlColors(hasContainer = true, hasBorder = false)
          outlined = disabledControlColors(hasContainer = false, hasBorder = true)
          textOnly = disabledControlColors(hasContainer = false, hasBorder = false)
        }
        GlorianaTheme(WidthClass.Compact, dark = true) {
          darkFilled = disabledControlColors(hasContainer = true, hasBorder = false)
        }
      }
      val containerAlpha = ElizabethTokens.disabledContainerAlpha
      val contentAlpha = ElizabethTokens.disabledAlpha
      assertEquals(LightLookColors.text.copy(alpha = containerAlpha), filled.container)
      assertEquals(Color.Transparent, filled.border)
      assertEquals(LightLookColors.text.copy(alpha = contentAlpha), filled.content)

      assertEquals(Color.Transparent, outlined.container)
      assertEquals(LightLookColors.text.copy(alpha = containerAlpha), outlined.border)
      assertEquals(LightLookColors.text.copy(alpha = contentAlpha), outlined.content)

      assertEquals(Color.Transparent, textOnly.container)
      assertEquals(Color.Transparent, textOnly.border)
      assertEquals(LightLookColors.text.copy(alpha = contentAlpha), textOnly.content)

      assertEquals(DarkLookColors.text.copy(alpha = containerAlpha), darkFilled.container)
      assertEquals(DarkLookColors.text.copy(alpha = contentAlpha), darkFilled.content)
    }

  @HeavyScreenshot
  @Test
  fun `a disabled tappable control takes no events and fades to disabledAlpha`() = runComposeUiTest {
    var clicks = 0
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = true) {
        val colors = GlorianaTheme.colors
        Box(Modifier.background(colors.canvas).padding(16.dp)) {
          Box(
            Modifier
              .size(48.dp)
              .testTag(CONTROL_TAG)
              .fadeWhenDisabled(enabled = false)
              .tappable(RectangleShape, enabled = false) { clicks++ }
              .background(colors.accent),
          )
        }
      }
    }
    onNodeWithTag(CONTROL_TAG).performClick()
    assertEquals(0, clicks)

    val bounds = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().boundsInRoot
    val cx = ((bounds.left + bounds.right) / 2).toInt()
    val cy = ((bounds.top + bounds.bottom) / 2).toInt()
    val expected = LightLookColors.accent
      .copy(alpha = ElizabethTokens.disabledAlpha)
      .compositeOver(LightLookColors.canvas)
    assertColorNear(expected, onRoot().captureToImage().toPixelMap()[cx, cy], "disabled alpha")
  }

  @HeavyScreenshot
  @Test
  fun `BusyContent keeps label visible and cross-fades only the trailing slot on effects fast`() {
    val animated = sampleBusyContent(reducedMotion = false)
    listOf(animated.resting, animated.fading, animated.settled).forEach { frame ->
      assertEquals(animated.resting.control, frame.control)
      assertEquals(animated.resting.label, frame.label)
      assertColorNear(LightLookColors.text, frame.labelColor, "label stays visible")
    }
    assertColorNear(LightLookColors.danger, animated.resting.slotColor, "resting trailing icon")
    assertTrue(
      channelDistance(animated.fading.slotColor, LightLookColors.danger) > MID_EPSILON &&
        channelDistance(animated.fading.slotColor, LightLookColors.accent) > MID_EPSILON,
      "trailing slot should cross-fade on effects.fast: ${animated.fading.slotColor}",
    )
    assertColorNear(LightLookColors.accent, animated.settled.slotColor, "busy dot replaces trailing icon")

    val reduced = sampleBusyContent(reducedMotion = true)
    assertColorNear(LightLookColors.accent, reduced.fading.slotColor, "reduced-motion trailing slot snaps")
  }

  @HeavyScreenshot
  @Test
  fun `ControlFrame draws state layer in contentColor and keeps focus ring across selection changes`() =
    runComposeUiTest {
      val source = MutableInteractionSource()
      var selected by mutableStateOf(false)
      setContent {
        GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = true) {
          val colors = GlorianaTheme.colors
          val fill = if (selected) colors.accent else colors.raised
          val content = if (selected) colors.accentFg else colors.text
          Box(Modifier.background(colors.canvas).padding(16.dp)) {
            ControlFrame(
              interactionSource = source,
              shape = RectangleShape,
              feedback = GlorianaIndication.Feedback.Standard,
              contentColor = content,
            ) {
              Box(Modifier.size(48.dp).testTag(CONTROL_TAG).background(fill))
            }
          }
        }
      }
      val bounds = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().boundsInRoot
      val cx = ((bounds.left + bounds.right) / 2).toInt()
      val cy = ((bounds.top + bounds.bottom) / 2).toInt()
      val ringY = (bounds.top - with(density) { FocusRingCenterOffset.toPx() }).toInt()

      source.tryEmit(FocusInteraction.Focus())
      source.tryEmit(PressInteraction.Press(Offset.Zero))
      waitForIdle()
      val unselectedPixels = onRoot().captureToImage().toPixelMap()
      assertColorNear(
        LightLookColors.text.copy(alpha = ElizabethTokens.stateLayerPressed).compositeOver(LightLookColors.raised),
        unselectedPixels[cx, cy],
        "unselected state layer",
      )
      assertColorNear(LightLookColors.accent, unselectedPixels[cx, ringY], "focus ring before selection")

      selected = true
      waitForIdle()
      val selectedPixels = onRoot().captureToImage().toPixelMap()
      assertColorNear(
        LightLookColors.accentFg.copy(alpha = ElizabethTokens.stateLayerPressed).compositeOver(LightLookColors.accent),
        selectedPixels[cx, cy],
        "selected state layer in accentFg",
      )
      assertColorNear(LightLookColors.accent, selectedPixels[cx, ringY], "focus ring kept after selection")
    }

  @HeavyScreenshot
  @Test
  fun `ListRow selection colour animates on effects fast and snaps under reduced motion`() {
    fun sampleMidRowPixel(reducedMotion: Boolean): Color {
      var pixel = Color.Unspecified
      runComposeUiTest {
        mainClock.autoAdvance = false
        var selected by mutableStateOf(false)
        setContent {
          GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = reducedMotion) {
            Box(Modifier.size(200.dp, 64.dp).background(GlorianaTheme.colors.canvas)) {
              ListRow(
                name = AnnotatedString("Row"),
                line = null,
                onClick = {},
                avatar = { Box(Modifier.size(24.dp)) },
                selection = if (selected) RowSelection.Selected else RowSelection.Unselected,
                modifier = Modifier.testTag(CONTROL_TAG),
              )
            }
          }
        }
        mainClock.advanceTimeBy(FRAME_MILLIS)
        val bounds = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().boundsInRoot
        val px = (bounds.right - with(density) { 12.dp.toPx() }).toInt()
        val py = ((bounds.top + bounds.bottom) / 2).toInt()
        selected = true
        repeat(3) { mainClock.advanceTimeBy(FRAME_MILLIS) }
        pixel = onRoot().captureToImage().toPixelMap()[px, py]
      }
      return pixel
    }

    val animated = sampleMidRowPixel(reducedMotion = false)
    assertTrue(
      channelDistance(animated, LightLookColors.canvas) > MID_EPSILON &&
        channelDistance(animated, LightLookColors.accentSoft) > MID_EPSILON,
      "ListRow selection colour should be mid-animation: $animated",
    )
    assertColorNear(
      LightLookColors.accentSoft,
      sampleMidRowPixel(reducedMotion = true),
      "ListRow selection colour snaps under reduced motion",
    )
  }
}
