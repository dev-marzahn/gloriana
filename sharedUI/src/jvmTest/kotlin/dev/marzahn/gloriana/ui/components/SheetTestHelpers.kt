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
  val tops = mutableListOf<Dp>()
  repeat(OPENING_SAMPLE_FRAMES) {
    mainClock.advanceTimeByFrame()
    if (onAllNodesWithText(anchorText).fetchSemanticsNodes().isNotEmpty()) {
      tops += onNodeWithText(anchorText).getBoundsInRoot().top
    }
  }
  mainClock.autoAdvance = true
  waitForIdle()

  val restingTop = onNodeWithText(anchorText).assertPartialIn(viewportHeight).top
  val minTop = tops.minOrNull() ?: restingTop
  assertTrue(
    minTop >= restingTop - SubPixelTolerance,
    "Sheet opened taller than its resting height: minTop=$minTop vs restingTop=$restingTop (samples=$tops)",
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
  handle.performTouchInput {
    swipeDown(startY = centerY, endY = centerY + (viewportHeight / 2).value, durationMillis = COLLAPSE_DURATION_MS)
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
