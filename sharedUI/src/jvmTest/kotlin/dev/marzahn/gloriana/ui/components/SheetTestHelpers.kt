package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.assertTrue

internal val SheetPhoneWidth = 400.dp
internal val SheetPhoneViewportHeight = 800.dp
private const val DRAG_DURATION_MS = 300L
private const val COLLAPSE_DURATION_MS = 400L
private const val OPENING_SAMPLE_FRAMES = 80
private val SubPixelTolerance = 0.5.dp

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.assertSheetNeverOpensLargerThanRestingHeight(
  anchorText: String,
  viewportHeight: Dp = SheetPhoneViewportHeight,
) {
  val tops = sampleTopsDuringOpening(anchorText)
  val restingTop = onNodeWithText(anchorText).assertPartialIn(viewportHeight).top
  assertMonotonicWithoutOvershoot(tops, restingTop)
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.sampleTopsDuringOpening(
  anchorText: String,
  frames: Int = OPENING_SAMPLE_FRAMES,
): List<Dp> {
  val tops = mutableListOf<Dp>()
  repeat(frames) {
    mainClock.advanceTimeByFrame()
    if (onAllNodesWithText(anchorText).fetchSemanticsNodes().isNotEmpty()) {
      tops += onNodeWithText(anchorText).getBoundsInRoot().top
    }
  }
  mainClock.autoAdvance = true
  waitForIdle()
  return tops
}

internal fun assertMonotonicWithoutOvershoot(tops: List<Dp>, restingTop: Dp) {
  val minTop = tops.minOrNull() ?: restingTop
  assertTrue(
    minTop >= restingTop - SubPixelTolerance,
    "Sheet opened taller than its resting height: minTop=$minTop vs restingTop=$restingTop (samples=$tops)",
  )
  for (index in 1 until tops.size) {
    val previous = tops[index - 1]
    val current = tops[index]
    assertTrue(
      current <= previous + SubPixelTolerance,
      "Sheet top dropped back down at frame $index: $previous -> $current (samples=$tops)",
    )
  }
}

internal fun assertTopSteady(before: Dp, after: Dp, reason: String) {
  val delta = abs((after - before).value).dp
  assertTrue(
    delta <= SubPixelTolerance,
    "Sheet top moved $reason: before=$before after=$after",
  )
}

@OptIn(ExperimentalTestApi::class)
internal fun SemanticsNodeInteraction.assertPartialIn(viewportHeight: Dp): DpRect {
  val bounds = assertIsDisplayed().getBoundsInRoot()
  assertTrue(bounds.top >= viewportHeight / 2, "Expected sheet in bottom half of $viewportHeight, got $bounds")
  return bounds
}

@OptIn(ExperimentalTestApi::class)
internal fun SemanticsNodeInteraction.assertExpandedIn(viewportHeight: Dp): DpRect {
  val bounds = assertIsDisplayed().getBoundsInRoot()
  assertTrue(bounds.top < viewportHeight / 4, "Expected sheet expanded near top of $viewportHeight, got $bounds")
  return bounds
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.expandByDrag(handle: SemanticsNodeInteraction, viewportHeight: Dp) {
  handle.performTouchInput {
    swipeUp(startY = centerY, endY = centerY - (viewportHeight / 2).value, durationMillis = DRAG_DURATION_MS)
  }
  waitForIdle()
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.collapseByDrag(handle: SemanticsNodeInteraction, viewportHeight: Dp) {
  val dragThatEndsAboveHalfWay = viewportHeight * 3 / 8
  handle.performTouchInput {
    swipeDown(
      startY = centerY,
      endY = centerY + dragThatEndsAboveHalfWay.value,
      durationMillis = COLLAPSE_DURATION_MS,
    )
  }
  waitForIdle()
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.dismissByDrag(handle: SemanticsNodeInteraction, viewportHeight: Dp) {
  handle.performTouchInput {
    swipeDown(startY = centerY, endY = viewportHeight.value, durationMillis = DRAG_DURATION_MS)
  }
  waitForIdle()
}
