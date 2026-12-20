package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.DisabledControlColors
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.disabledControlColors
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val CONTROL_TAG = "shared-control"
private const val LABEL_TAG = "busy-label"
private const val INDICATOR_TAG = "busy-indicator"
private const val TRAILING_DESC = "Action icon"
private const val INDICATOR_DESC = "Busy indicator"
private const val FRAME_MILLIS = 16L
private const val COLOR_TOLERANCE = 0.03f
private const val MID_EPSILON = 0.005f
private const val MIN_INDICATOR_CONTRAST = 3f
private const val WCAG_LUMINANCE_OFFSET = 0.05f
private val RingCenterOffset = ElizabethTokens.focusOffset + ElizabethTokens.focusWidth / 2

private fun channelDistance(a: Color, b: Color): Float =
  maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))

private fun contrastRatio(a: Color, b: Color): Float {
  val lighter = maxOf(a.luminance(), b.luminance())
  val darker = minOf(a.luminance(), b.luminance())
  return (lighter + WCAG_LUMINANCE_OFFSET) / (darker + WCAG_LUMINANCE_OFFSET)
}

private fun assertTranslucentBlend(container: Color, content: Color, actual: Color, label: String) {
  assertTrue(
    channelDistance(actual, container) > MID_EPSILON &&
      channelDistance(actual, content) > MID_EPSILON,
    "$label should blend container=$container and content=$content, actual=$actual",
  )
  listOf(
    Triple(container.red, content.red, actual.red),
    Triple(container.green, content.green, actual.green),
    Triple(container.blue, content.blue, actual.blue),
  ).forEach { (from, to, value) ->
    assertTrue(
      value in (minOf(from, to) - COLOR_TOLERANCE)..(maxOf(from, to) + COLOR_TOLERANCE),
      "$label channel out of container..content bounds: container=$container content=$content actual=$actual",
    )
  }
}

private fun PixelMap.sampleRenderedHalo(
  radialXs: IntRange,
  centerY: Int,
  dotPixel: Color,
  containerPixel: Color,
  label: String,
): Color {
  val dotOuterX = radialXs.takeWhile { channelDistance(this[it, centerY], dotPixel) <= COLOR_TOLERANCE }.last()
  val haloOuterX = radialXs.last { channelDistance(this[it, centerY], containerPixel) > MID_EPSILON }
  val haloInnerX = dotOuterX + 1
  assertTrue(
    haloOuterX > haloInnerX,
    "$label should render a halo beyond the dot: dotOuterX=$dotOuterX haloOuterX=$haloOuterX",
  )
  return this[(haloInnerX + haloOuterX) / 2, centerY]
}

private fun PixelMap.atCenter(rect: Rect): Color =
  this[((rect.left + rect.right) / 2).toInt(), ((rect.top + rect.bottom) / 2).toInt()]

private fun assertColorNear(expected: Color, actual: Color, label: String = "") {
  assertTrue(
    abs(expected.red - actual.red) <= COLOR_TOLERANCE &&
      abs(expected.green - actual.green) <= COLOR_TOLERANCE &&
      abs(expected.blue - actual.blue) <= COLOR_TOLERANCE,
    "$label expected=$expected actual=$actual",
  )
}

private data class BusySurfaceCase(
  val name: String,
  val dark: Boolean,
  val container: Color,
  val content: Color,
)

private data class BusySample(
  val restingControlCenterX: Float,
  val restingWidth: Float,
  val midWidth: Float,
  val settledWidth: Float,
  val restingLabelCenterX: Float,
  val midLabelCenterX: Float,
  val settledLabelCenterX: Float,
  val settledLabelRight: Float,
  val settledIndicatorLeft: Float,
  val restingLabel: Color,
  val restingSlot: Color,
  val midLabel: Color,
  val midSlot: Color,
  val settledLabel: Color,
  val settledSlot: Color,
)

@Composable
private fun BusyContentFixture(busy: Boolean, reducedMotion: Boolean, hasTrailing: Boolean) {
  GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = reducedMotion) {
    val colors = GlorianaTheme.colors
    val trailing: (@Composable () -> Unit)? = if (hasTrailing) {
      { Box(Modifier.size(18.dp).semantics { contentDescription = TRAILING_DESC }.background(colors.danger)) }
    } else {
      null
    }
    Box(Modifier.background(colors.canvas).padding(16.dp)) {
      BusyContent(
        busy = busy,
        modifier = Modifier.testTag(CONTROL_TAG),
        trailing = trailing,
        indicator = {
          Box(
            Modifier
              .size(14.dp)
              .testTag(INDICATOR_TAG)
              .semantics { contentDescription = INDICATOR_DESC }
              .background(colors.accent),
          )
        },
      ) {
        Box(Modifier.size(40.dp, 16.dp).testTag(LABEL_TAG).background(colors.text))
      }
    }
  }
}

@OptIn(ExperimentalTestApi::class)
private fun sampleBusyContent(reducedMotion: Boolean, hasTrailing: Boolean): BusySample {
  lateinit var result: BusySample
  runComposeUiTest {
    mainClock.autoAdvance = false
    var busy by mutableStateOf(false)
    setContent { BusyContentFixture(busy, reducedMotion, hasTrailing) }
    mainClock.advanceTimeBy(FRAME_MILLIS)
    val restingControl = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().boundsInRoot
    val restingLabel = onNodeWithTag(LABEL_TAG).fetchSemanticsNode().boundsInRoot
    if (hasTrailing) onNodeWithContentDescription(TRAILING_DESC).assertExists()
    onNodeWithContentDescription(INDICATOR_DESC).assertDoesNotExist()
    val restingPixels = onRoot().captureToImage().toPixelMap()

    busy = true
    repeat(3) { mainClock.advanceTimeBy(FRAME_MILLIS) }
    val midWidth = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().boundsInRoot.width
    val midLabel = onNodeWithTag(LABEL_TAG).fetchSemanticsNode().boundsInRoot
    val midPixels = onRoot().captureToImage().toPixelMap()

    mainClock.advanceTimeBy(1_000L)
    val settledWidth = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().boundsInRoot.width
    val settledLabel = onNodeWithTag(LABEL_TAG).fetchSemanticsNode().boundsInRoot
    val settledIndicator = onNodeWithTag(INDICATOR_TAG).fetchSemanticsNode().boundsInRoot
    onNodeWithContentDescription(TRAILING_DESC).assertDoesNotExist()
    onNodeWithContentDescription(INDICATOR_DESC).assertExists()
    val settledPixels = onRoot().captureToImage().toPixelMap()

    result = BusySample(
      restingControlCenterX = restingControl.center.x,
      restingWidth = restingControl.width,
      midWidth = midWidth,
      settledWidth = settledWidth,
      restingLabelCenterX = restingLabel.center.x,
      midLabelCenterX = midLabel.center.x,
      settledLabelCenterX = settledLabel.center.x,
      settledLabelRight = settledLabel.right,
      settledIndicatorLeft = settledIndicator.left,
      restingLabel = restingPixels.atCenter(restingLabel),
      restingSlot = restingPixels.atCenter(settledIndicator),
      midLabel = midPixels.atCenter(midLabel),
      midSlot = midPixels.atCenter(settledIndicator),
      settledLabel = settledPixels.atCenter(settledLabel),
      settledSlot = settledPixels.atCenter(settledIndicator),
    )
  }
  return result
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

  @HeavyUi
  @Test
  fun `a busy control keeps its width announces progress and ignores a second activation`() = runComposeUiTest {
    var busy by mutableStateOf(false)
    var clicks = 0
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = true) {
        Box(
          Modifier
            .testTag(CONTROL_TAG)
            .tappable(RectangleShape, busy = busy, busyDescription = "Saving") { clicks++ }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
          BusyContent(busy = busy) {
            Text("Save changes")
          }
        }
      }
    }
    val restingBounds = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().boundsInRoot
    assertNull(onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))

    onNodeWithTag(CONTROL_TAG).performClick()
    assertEquals(1, clicks)

    busy = true
    waitForIdle()
    val busyNode = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode()
    assertEquals(restingBounds.width, busyNode.boundsInRoot.width)
    assertEquals("Saving", busyNode.config.getOrNull(SemanticsProperties.StateDescription))
    assertEquals(LiveRegionMode.Polite, busyNode.config.getOrNull(SemanticsProperties.LiveRegion))

    onNodeWithTag(CONTROL_TAG).performClick()
    assertEquals(1, clicks)

    busy = false
    waitForIdle()
    onNodeWithTag(CONTROL_TAG).performClick()
    assertEquals(2, clicks)
  }

  @HeavyScreenshot
  @Test
  fun `BusyContent keeps label visible and cross-fades only the trailing slot on effects fast`() {
    val animated = sampleBusyContent(reducedMotion = false, hasTrailing = true)
    assertEquals(animated.restingWidth, animated.midWidth)
    assertEquals(animated.restingWidth, animated.settledWidth)
    assertColorNear(LightLookColors.text, animated.restingLabel, "resting label")
    assertColorNear(LightLookColors.danger, animated.restingSlot, "resting trailing icon")
    assertColorNear(LightLookColors.text, animated.midLabel, "mid-transition label stays visible")
    assertTrue(
      channelDistance(animated.midSlot, LightLookColors.danger) > MID_EPSILON &&
        channelDistance(animated.midSlot, LightLookColors.accent) > MID_EPSILON,
      "trailing slot should cross-fade on effects.fast: ${animated.midSlot}",
    )
    assertColorNear(LightLookColors.text, animated.settledLabel, "busy label stays visible")
    assertColorNear(LightLookColors.accent, animated.settledSlot, "busy indicator replaces trailing icon")

    val reduced = sampleBusyContent(reducedMotion = true, hasTrailing = true)
    assertEquals(reduced.restingWidth, reduced.midWidth)
    assertColorNear(LightLookColors.text, reduced.midLabel, "reduced-motion label stays visible")
    assertColorNear(LightLookColors.accent, reduced.midSlot, "reduced-motion trailing slot snaps")
  }

  @HeavyScreenshot
  @Test
  fun `BusyContent centres label at rest without a trailing icon and slides it before the busy indicator`() {
    val animated = sampleBusyContent(reducedMotion = false, hasTrailing = false)
    assertEquals(animated.restingWidth, animated.midWidth)
    assertEquals(animated.restingWidth, animated.settledWidth)
    assertTrue(
      abs(animated.restingLabelCenterX - animated.restingControlCenterX) <= 1f,
      "label without trailing icon should be centred at rest",
    )
    assertTrue(
      animated.midLabelCenterX < animated.restingLabelCenterX &&
        animated.midLabelCenterX > animated.settledLabelCenterX,
      "label without trailing icon should slide toward busy position",
    )
    assertTrue(
      animated.settledLabelRight < animated.settledIndicatorLeft,
      "label without trailing icon should sit before indicator when busy",
    )
    assertColorNear(LightLookColors.text, animated.restingLabel, "no-trailing resting label")
    assertColorNear(LightLookColors.canvas, animated.restingSlot, "no-trailing resting slot empty")
    assertColorNear(LightLookColors.text, animated.midLabel, "no-trailing mid-transition label visible")
    assertTrue(
      channelDistance(animated.midSlot, LightLookColors.canvas) > MID_EPSILON &&
        channelDistance(animated.midSlot, LightLookColors.accent) > MID_EPSILON,
      "no-trailing indicator should fade in on effects.fast: ${animated.midSlot}",
    )
    assertColorNear(LightLookColors.text, animated.settledLabel, "no-trailing busy label visible")
    assertColorNear(LightLookColors.accent, animated.settledSlot, "no-trailing busy indicator shown")

    val reduced = sampleBusyContent(reducedMotion = true, hasTrailing = false)
    assertEquals(reduced.restingWidth, reduced.midWidth)
    assertEquals(reduced.settledLabelCenterX, reduced.midLabelCenterX)
    assertColorNear(LightLookColors.text, reduced.midLabel, "no-trailing reduced-motion label visible")
    assertColorNear(LightLookColors.accent, reduced.midSlot, "no-trailing reduced-motion indicator snaps")
  }

  @HeavyUi
  @Test
  fun `paddedTarget announces progress and ignores repeats when busy`() = runComposeUiTest {
    val source = MutableInteractionSource()
    var busy by mutableStateOf(true)
    var clicks = 0
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = true) {
        Box(
          Modifier
            .size(48.dp)
            .testTag(CONTROL_TAG)
            .paddedTarget(
              interactionSource = source,
              padding = PaddingValues(0.dp),
              enabled = true,
              takesFocus = true,
              onClick = { clicks++ },
              busy = busy,
              busyDescription = "Working",
            ),
        )
      }
    }
    val busyNode = onNodeWithTag(CONTROL_TAG).fetchSemanticsNode()
    assertEquals("Working", busyNode.config.getOrNull(SemanticsProperties.StateDescription))
    assertEquals(LiveRegionMode.Polite, busyNode.config.getOrNull(SemanticsProperties.LiveRegion))

    onNodeWithTag(CONTROL_TAG).performClick()
    assertEquals(0, clicks)

    busy = false
    waitForIdle()
    assertNull(onNodeWithTag(CONTROL_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    onNodeWithTag(CONTROL_TAG).performClick()
    assertEquals(1, clicks)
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
      val ringY = (bounds.top - with(density) { RingCenterOffset.toPx() }).toInt()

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

  @HeavyScreenshot
  @Test
  fun `BusyContent default indicator draws in LocalContentColor and contrasts on filled containers`() =
    runComposeUiTest {
      val cases = listOf(
        Triple(false, "light", LightLookColors),
        Triple(true, "dark", DarkLookColors),
      ).flatMap { (dark, mode, colors) ->
        listOf(
          BusySurfaceCase("$mode-accent", dark, colors.accent, colors.accentFg),
          BusySurfaceCase("$mode-danger", dark, colors.danger, colors.onDanger),
          BusySurfaceCase("$mode-inverse", dark, colors.inverse, colors.inverseFg),
          BusySurfaceCase("$mode-neutral", dark, colors.raised, colors.text),
        )
      }

      setContent {
        Column {
          cases.forEach { surface ->
            GlorianaTheme(WidthClass.Compact, dark = surface.dark, reducedMotion = true) {
              Box(Modifier.background(surface.container).padding(8.dp)) {
                CompositionLocalProvider(LocalContentColor provides surface.content) {
                  BusyContent(busy = true, modifier = Modifier.testTag("$CONTROL_TAG-${surface.name}")) {
                    Box(Modifier.size(40.dp, 16.dp).testTag("$LABEL_TAG-${surface.name}"))
                  }
                }
              }
            }
          }
        }
      }

      waitForIdle()
      val gapPx = with(density) { ElizabethTokens.space8.toPx() }
      val containerInsetPx = with(density) { 4.dp.toPx() }.toInt()
      val pixels = onRoot().captureToImage().toPixelMap()
      cases.forEach { surface ->
        val controlBounds = onNodeWithTag("$CONTROL_TAG-${surface.name}").fetchSemanticsNode().boundsInRoot
        val labelBounds = onNodeWithTag("$LABEL_TAG-${surface.name}").fetchSemanticsNode().boundsInRoot
        val indicatorLeft = labelBounds.right + gapPx
        val indicatorCenterX = ((indicatorLeft + controlBounds.right) / 2f).toInt()
        val dotCenterY = ((controlBounds.top + controlBounds.bottom) / 2f).toInt()
        val containerPixel = pixels[(controlBounds.left - containerInsetPx).toInt(), dotCenterY]
        val dotPixel = pixels[indicatorCenterX, dotCenterY]
        assertColorNear(surface.container, containerPixel, "${surface.name} container")
        assertColorNear(surface.content, dotPixel, "${surface.name} busy dot")
        assertTrue(
          contrastRatio(dotPixel, containerPixel) >= MIN_INDICATOR_CONTRAST,
          "${surface.name} busy dot should contrast against container: dot=$dotPixel container=$containerPixel",
        )
        val haloPixel = pixels.sampleRenderedHalo(
          radialXs = indicatorCenterX..controlBounds.right.toInt(),
          centerY = dotCenterY,
          dotPixel = dotPixel,
          containerPixel = containerPixel,
          label = "${surface.name} busy halo",
        )
        assertTranslucentBlend(containerPixel, dotPixel, haloPixel, "${surface.name} busy halo")
      }
    }
}
