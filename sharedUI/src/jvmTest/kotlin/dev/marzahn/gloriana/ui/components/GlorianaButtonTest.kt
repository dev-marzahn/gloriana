package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.disabled
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class GlorianaButtonTest {
  private val label = "label"

  @HeavyUi
  @Test
  fun phoneButtonsKeepRoomForAFingerAroundWhatTheyDraw() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaButton(label, {}, Modifier.testTag(TARGET), kind = ButtonKind.Primary)
      }
    }
    assertRoomForAFingerAroundTheControl()
  }

  private fun ComposeUiTest.assertRoomForAFingerAroundTheControl() {
    val room = onNodeWithTag(TARGET)
      .assertHeightIsAtLeast(PlatformMinimumTouchTarget)
      .assertWidthIsAtLeast(PlatformMinimumTouchTarget)
      .getUnclippedBoundsInRoot()
    val drawn = onNode(hasClickAction()).getUnclippedBoundsInRoot()
    assertTrue(drawn.height < room.height, "the control $drawn draws over all of its target $room")
  }

  @HeavyUi
  @Test
  fun aSpokenLabelIsAllAScreenReaderReadsOfTheButton() = runComposeUiTest {
    var clicked = false
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaButton(label, { clicked = true }, spokenLabel = "spoken")
      }
    }
    val button = onNode(hasClickAction()).fetchSemanticsNode().config
    assertEquals(listOf("spoken"), button.getOrNull(SemanticsProperties.ContentDescription))
    assertNull(button.getOrNull(SemanticsProperties.Text))
    assertEquals(label, button.getOrNull(UnheardCopy)?.text)
    assertEquals(Role.Button, button.getOrNull(SemanticsProperties.Role))
    onNode(hasClickAction()).performClick()
    assertTrue(clicked)
  }

  @HeavyUi
  @Test
  fun expandedSmallButtonsHaveNoTouchTargetPadding() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        GlorianaButton(label, {}, Modifier.testTag(TARGET), size = ButtonSize.Small)
      }
    }
    val drawn = onNode(hasClickAction()).getUnclippedBoundsInRoot()
    onNodeWithTag(TARGET).assertHeightIsEqualTo(drawn.height)
  }

  @HeavyUi
  @Test
  fun phoneIconButtonsKeepRoomForAFingerAroundWhatTheyDraw() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaIconButton(Res.drawable.ic_close, label, {}, Modifier.testTag(TARGET))
      }
    }
    assertRoomForAFingerAroundTheControl()
  }

  @HeavyUi
  @Test
  fun outlinedIconButtonsDrawRoundWithRoomForAFingerOnPhone() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaIconButton(Res.drawable.ic_close, label, {}, Modifier.testTag(TARGET), kind = IconButtonKind.Outlined)
      }
    }
    assertRoomForAFingerAroundTheControl()
    val drawn = onNode(hasClickAction()).getUnclippedBoundsInRoot()
    assertEquals(drawn.height, drawn.width, "the outline is not round")
  }

  @HeavyScreenshot
  @Test
  fun disabledOutlinedIconButtonsDrawContainerAndBorderWithoutShadow() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          GlorianaIconButton(Res.drawable.ic_close, label, {}, enabled = false, kind = IconButtonKind.Outlined)
        }
      }
    }
    val button = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    val pixels = onRoot().captureToImage().toPixelMap()
    val rings = (1..8).map { distance -> button.inflate(with(density) { distance.dp.toPx() }) }
    val shaded = rings.flatMap(::ringPixels).filter { (x, y) -> pixels[x, y] != canvas }
    assertEquals(emptyList(), shaded)

    val centerX = ((button.left + button.right) / 2).toInt()
    val borderY = button.top.toInt()
    val fillY = (button.top + with(density) { 4.dp.toPx() }).toInt()
    val expectedFill = LightLookColors.raised.disabled().compositeOver(canvas)
    val expectedBorder = LightLookColors.borderStrong.disabled().compositeOver(expectedFill)
    assertColorNear(expectedFill, pixels[centerX, fillY])
    assertColorNear(expectedBorder, pixels[centerX, borderY])
  }

  @HeavyScreenshot
  @Test
  fun ghostIconButtonsDrawNeitherContainerNorBorderAtRest() = runComposeUiTest {
    val canvas = LightLookColors.canvas
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = false) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          GlorianaIconButton(Res.drawable.ic_close, label, {}, kind = IconButtonKind.Ghost)
        }
      }
    }
    val button = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    val pixels = onRoot().captureToImage().toPixelMap()
    val rings = (1..8).map { distance -> button.inflate(with(density) { distance.dp.toPx() }) }
    val shaded = rings.flatMap(::ringPixels).filter { (x, y) -> pixels[x, y] != canvas }
    assertEquals(emptyList(), shaded)

    val centerX = ((button.left + button.right) / 2).toInt()
    val borderY = button.top.toInt()
    val fillY = (button.top + with(density) { 4.dp.toPx() }).toInt()
    assertEquals(canvas, pixels[centerX, borderY])
    assertEquals(canvas, pixels[centerX, fillY])
  }

  private fun assertColorNear(expected: Color, actual: Color) {
    val tolerance = 0.02f
    assertTrue(
      abs(expected.red - actual.red) <= tolerance &&
        abs(expected.green - actual.green) <= tolerance &&
        abs(expected.blue - actual.blue) <= tolerance,
      "expected $expected near $actual",
    )
  }

  @HeavyScreenshot
  @Test
  fun enabledPrimaryButtonsCastNoShadowInLightMode() =
    assertPrimaryButtonCastsNoShadow(dark = false, canvas = LightLookColors.canvas)

  @HeavyScreenshot
  @Test
  fun enabledPrimaryButtonsCastNoShadowInDarkMode() =
    assertPrimaryButtonCastsNoShadow(dark = true, canvas = DarkLookColors.canvas)

  private fun assertPrimaryButtonCastsNoShadow(dark: Boolean, canvas: Color) = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = dark) {
        Box(Modifier.background(canvas).padding(24.dp)) {
          GlorianaButton(label, {}, kind = ButtonKind.Primary)
        }
      }
    }
    val button = onNode(hasClickAction()).fetchSemanticsNode().boundsInRoot
    val pixels = onRoot().captureToImage().toPixelMap()
    val rings = (1..8).map { distance -> button.inflate(with(density) { distance.dp.toPx() }) }
    val shaded = rings.flatMap(::ringPixels).filter { (x, y) -> pixels[x, y] != canvas }
    assertEquals(emptyList(), shaded)
  }

  private fun ringPixels(ring: Rect): List<Pair<Int, Int>> {
    val left = ring.left.toInt()
    val top = ring.top.toInt()
    val right = ring.right.toInt()
    val bottom = ring.bottom.toInt()
    val rows = (left..right).flatMap { x -> listOf(x to top, x to bottom) }
    val columns = (top..bottom).flatMap { y -> listOf(left to y, right to y) }
    return rows + columns
  }

  private companion object {
    const val TARGET = "target"
  }
}
