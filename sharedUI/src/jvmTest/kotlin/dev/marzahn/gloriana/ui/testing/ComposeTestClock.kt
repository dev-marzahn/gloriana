package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.advanceFramesUntil(maxFrames: Int = 30, condition: () -> Boolean) {
  repeat(maxFrames) {
    if (condition()) return
    mainClock.advanceTimeByFrame()
  }
  assertTrue(condition(), "Condition not reached within $maxFrames frames")
}
