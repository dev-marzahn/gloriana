package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val SETTLED_MILLIS = 2_000L
private const val MID_SETTLE_MILLIS = 48L
private const val PINCH_MILLIS = 200L
private const val TOLERANCE_PX = 1f
private const val SHORT_DRAG_PX = 90f
private const val DRAG_MILLIS = 150L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class FullScreenAvatarGestureTest {
  private fun SemanticsNodeInteraction.drawnWidth(): Float {
    val coordinates = fetchSemanticsNode().layoutInfo.coordinates
    val width = coordinates.size.width.toFloat()
    return coordinates.localToRoot(Offset(width, 0f)).x - coordinates.localToRoot(Offset.Zero).x
  }

  private fun SemanticsNodeInteraction.drawnCentreY(): Float {
    val coordinates = fetchSemanticsNode().layoutInfo.coordinates
    val height = coordinates.size.height.toFloat()
    return (coordinates.localToRoot(Offset.Zero).y + coordinates.localToRoot(Offset(0f, height)).y) / 2f
  }

  @Test
  fun `a pinch during a double-tap zoom takes the image from the settle`() = runComposeUiTest {
    mainClock.autoAdvance = false
    setContent {
      WithoutSystemBars {
        GlorianaTheme(WidthClass.Compact, dark = false) {
          FullScreenAvatar(name = "Aria", bitmap = ImageBitmap(200, 200), onClose = {})
        }
      }
    }
    mainClock.advanceTimeBy(SETTLED_MILLIS)
    val image = onNodeWithTag(AVATAR_VIEWER_IMAGE_TAG)
    val restWidth = image.drawnWidth()

    image.performTouchInput { doubleClick() }
    mainClock.advanceTimeBy(MID_SETTLE_MILLIS)
    val midSettle = image.drawnWidth()
    assertTrue(midSettle > restWidth, "the double tap starts zooming in: $midSettle")

    image.performTouchInput {
      pinch(
        start0 = center - Offset(width / 4f, 0f),
        end0 = center - Offset(width / 40f, 0f),
        start1 = center + Offset(width / 4f, 0f),
        end1 = center + Offset(width / 40f, 0f),
        durationMillis = PINCH_MILLIS,
      )
    }
    mainClock.advanceTimeBy(SETTLED_MILLIS)

    assertEquals(restWidth, image.drawnWidth(), TOLERANCE_PX)
  }

  @Test
  fun `a double tap during a drag's settle leaves the image centred`() = runComposeUiTest {
    mainClock.autoAdvance = false
    setContent {
      WithoutSystemBars {
        GlorianaTheme(WidthClass.Compact, dark = false) {
          FullScreenAvatar(name = "Aria", bitmap = ImageBitmap(200, 200), onClose = {})
        }
      }
    }
    mainClock.advanceTimeBy(SETTLED_MILLIS)
    val image = onNodeWithTag(AVATAR_VIEWER_IMAGE_TAG)
    val restCentre = image.drawnCentreY()

    image.performTouchInput {
      swipeDown(startY = centerY, endY = centerY + SHORT_DRAG_PX, durationMillis = DRAG_MILLIS)
    }
    mainClock.advanceTimeBy(MID_SETTLE_MILLIS)
    val midSettle = image.drawnCentreY()
    assertTrue(midSettle > restCentre + TOLERANCE_PX, "the drag is still settling: $midSettle")

    image.performTouchInput { doubleClick() }
    mainClock.advanceTimeBy(SETTLED_MILLIS)

    assertEquals(restCentre, image.drawnCentreY(), TOLERANCE_PX)
  }
}
