package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class StreamingCursorTest {
  private class Shown {
    var accent = Color.Unspecified
    var lineHeight = 0.dp
  }

  private fun ComposeUiTest.showCursor(reducedMotion: Boolean = false): Shown {
    val shown = Shown()
    mainClock.autoAdvance = false
    setContent {
      GlorianaTheme(WidthClass.Compact, reducedMotion = reducedMotion) {
        shown.accent = GlorianaTheme.colors.accent
        shown.lineHeight = with(density) { GlorianaTheme.type.message.lineHeight.toDp() }
        StreamingCursor(Modifier.testTag(CURSOR))
      }
    }
    mainClock.advanceTimeByFrame()
    return shown
  }

  private fun ComposeUiTest.cursorCenter(): Color {
    val pixels = onNodeWithTag(CURSOR).captureToImage().toPixelMap()
    return pixels[pixels.width / 2, pixels.height / 2]
  }

  @Test
  fun isAnUprightAccentBarOneMessageLineTall() = runComposeUiTest {
    val shown = showCursor()
    val bar = onNodeWithTag(CURSOR).assertHeightIsEqualTo(shown.lineHeight).getUnclippedBoundsInRoot()
    assertTrue(bar.width > 0.dp && bar.width < bar.height, "the cursor $bar is not an upright bar")
    assertEquals(shown.accent, cursorCenter())
  }

  @Test
  fun blinksHalfASecondOnAndHalfASecondOff() = runComposeUiTest {
    val shown = showCursor()
    mainClock.advanceTimeBy(INTO_HIDDEN_HALF_MILLIS)
    assertNotEquals(shown.accent, cursorCenter(), "hidden in the second half second")
    mainClock.advanceTimeBy(INTO_NEXT_SHOWN_HALF_MILLIS)
    assertEquals(shown.accent, cursorCenter(), "shown again in the next second")
  }

  @Test
  fun staysShownWithoutBlinkingWhenMotionIsReduced() = runComposeUiTest {
    val shown = showCursor(reducedMotion = true)
    mainClock.advanceTimeBy(INTO_HIDDEN_HALF_MILLIS)
    assertEquals(shown.accent, cursorCenter(), "still shown where it would blink off")
  }

  private companion object {
    const val CURSOR = "cursor"
    const val INTO_HIDDEN_HALF_MILLIS = 700L
    const val INTO_NEXT_SHOWN_HALF_MILLIS = 500L
  }
}
