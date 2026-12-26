package dev.marzahn.gloriana.ui.rendering.blocks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val BLOCK = "block"
private const val MID_MOTION_MS = 100L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class CollapsibleBlockMotionTest {
  @Test
  fun `section grows and shrinks through in-between heights`() = runComposeUiTest {
    var open by showBlock(reducedMotion = false)
    val closed = blockHeight()
    val opened = settledHeightAfter { open = true }

    open = false
    mainClock.advanceTimeBy(MID_MOTION_MS)
    assertTrue(blockHeight() in closed..opened && blockHeight() != closed && blockHeight() != opened)
    mainClock.autoAdvance = true
    waitForIdle()
    assertEquals(closed, blockHeight())

    mainClock.autoAdvance = false
    open = true
    mainClock.advanceTimeBy(MID_MOTION_MS)
    assertTrue(blockHeight() > closed && blockHeight() < opened)
  }

  @Test
  fun `section opens and closes at once under reduced motion`() = runComposeUiTest {
    var open by showBlock(reducedMotion = true)
    val closed = blockHeight()

    mainClock.autoAdvance = false
    open = true
    mainClock.advanceTimeByFrame()
    val opened = blockHeight()
    assertTrue(opened > closed)

    open = false
    mainClock.advanceTimeByFrame()
    assertEquals(closed, blockHeight())
  }

  private fun ComposeUiTest.showBlock(reducedMotion: Boolean) = mutableStateOf(false).also { open ->
    setContent {
      GlorianaTheme(WidthClass.Compact, reducedMotion = reducedMotion) {
        Box(Modifier.width(320.dp)) {
          CollapsibleBlock(
            open = open.value,
            onToggle = { open.value = !open.value },
            summary = { Text("Notes") },
            modifier = Modifier.testTag(BLOCK),
          ) {
            Box(Modifier.height(200.dp))
          }
        }
      }
    }
  }

  private fun ComposeUiTest.settledHeightAfter(change: () -> Unit): Dp {
    change()
    waitForIdle()
    mainClock.autoAdvance = false
    return blockHeight()
  }

  private fun ComposeUiTest.blockHeight(): Dp = onNodeWithTag(BLOCK).getBoundsInRoot().let { it.bottom - it.top }
}
