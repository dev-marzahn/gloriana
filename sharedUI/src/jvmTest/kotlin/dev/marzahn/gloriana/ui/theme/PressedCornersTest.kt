package dev.marzahn.gloriana.ui.theme

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val FRAME_MILLIS = 16L
private const val SETTLE_MILLIS = 1_000L
private const val PRESS_REACH_FRAMES = 2
private const val SIDE_PX = 40f
private const val CIRCLE_RADIUS_PX = SIDE_PX / 2
private const val PRESSED_RADIUS_PX = 10f
private const val TOLERANCE_PX = 0.05f

private fun Shape.radiusPx(): Float {
  val outline = createOutline(Size(SIDE_PX, SIDE_PX), LayoutDirection.Ltr, Density(1f))
  return assertIs<Outline.Rounded>(outline).roundRect.topLeftCornerRadius.x
}

@OptIn(ExperimentalTestApi::class)
class PressedCornersTest {
  private class Pressing(val source: MutableInteractionSource, val press: PressInteraction.Press)

  private fun pressedCircle(reducedMotion: Boolean, test: (Pressing, () -> PressedCorners) -> Unit) =
    runComposeUiTest {
      mainClock.autoAdvance = false
      val source = MutableInteractionSource()
      lateinit var corners: PressedCorners
      setContent {
        GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = reducedMotion) {
          corners = source.pressedCorners(GlorianaTheme.shapes.pill, PRESSED_RADIUS_PX.dp)
        }
      }
      mainClock.advanceTimeBy(FRAME_MILLIS)
      test(Pressing(source, PressInteraction.Press(Offset.Zero))) {
        mainClock.advanceTimeBy(FRAME_MILLIS)
        corners
      }
    }

  @HeavyUi
  @Test
  fun `a press tightens the corners on a spring and the release restores them`() =
    pressedCircle(reducedMotion = false) { pressing, frame ->
      assertEquals(CIRCLE_RADIUS_PX, frame().clipShape.radiusPx(), TOLERANCE_PX)
      pressing.source.tryEmit(pressing.press)
      repeat(PRESS_REACH_FRAMES) { frame() }
      val moving = frame().clipShape.radiusPx()
      assertTrue(moving > PRESSED_RADIUS_PX && moving < CIRCLE_RADIUS_PX, "mid-press radius $moving")
      repeat((SETTLE_MILLIS / FRAME_MILLIS).toInt()) { frame() }
      assertEquals(PRESSED_RADIUS_PX, frame().clipShape.radiusPx(), TOLERANCE_PX)
      pressing.source.tryEmit(PressInteraction.Release(pressing.press))
      repeat((SETTLE_MILLIS / FRAME_MILLIS).toInt()) { frame() }
      assertEquals(CIRCLE_RADIUS_PX, frame().clipShape.radiusPx(), TOLERANCE_PX)
    }

  @HeavyUi
  @Test
  fun `a cancelled press restores the corners`() = pressedCircle(reducedMotion = false) { pressing, frame ->
    pressing.source.tryEmit(pressing.press)
    repeat((SETTLE_MILLIS / FRAME_MILLIS).toInt()) { frame() }
    pressing.source.tryEmit(PressInteraction.Cancel(pressing.press))
    repeat((SETTLE_MILLIS / FRAME_MILLIS).toInt()) { frame() }
    assertEquals(CIRCLE_RADIUS_PX, frame().clipShape.radiusPx(), TOLERANCE_PX)
  }

  @HeavyUi
  @Test
  fun `under reduced motion the corners take the pressed shape at once`() =
    pressedCircle(reducedMotion = true) { pressing, frame ->
      pressing.source.tryEmit(pressing.press)
      repeat(PRESS_REACH_FRAMES) { frame() }
      assertEquals(PRESSED_RADIUS_PX, frame().clipShape.radiusPx(), TOLERANCE_PX)
    }

  @HeavyUi
  @Test
  fun `the draw shape stays one object and follows the press`() =
    pressedCircle(reducedMotion = false) { pressing, frame ->
      val drawShape = frame().drawShape
      pressing.source.tryEmit(pressing.press)
      repeat((SETTLE_MILLIS / FRAME_MILLIS).toInt()) { frame() }
      assertSame(drawShape, frame().drawShape)
      assertEquals(PRESSED_RADIUS_PX, drawShape.radiusPx(), TOLERANCE_PX)
    }
}
