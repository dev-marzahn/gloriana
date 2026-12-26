package dev.marzahn.gloriana.ui.theme

import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WidthClassTest {
  private val smallerThanATouchTarget = PlatformMinimumTouchTarget / 2
  private val largerThanATouchTarget = PlatformMinimumTouchTarget * 2

  @Test
  fun widthClassesBreakAtMaterialsBreakpoints() {
    assertEquals(WidthClass.Compact, WidthClass.of(0.dp))
    assertEquals(WidthClass.Compact, WidthClass.of(599.9.dp))
    assertEquals(WidthClass.Medium, WidthClass.of(600.dp))
    assertEquals(WidthClass.Medium, WidthClass.of(839.9.dp))
    assertEquals(WidthClass.Expanded, WidthClass.of(840.dp))
    assertEquals(WidthClass.Expanded, WidthClass.of(1280.dp))
  }

  @Test
  fun aSmallControlGetsAFullTouchTargetOnTouchWidths() {
    listOf(WidthClass.Compact, WidthClass.Medium).forEach { widthClass ->
      assertTrue(widthClass.targetBox(smallerThanATouchTarget) >= PlatformMinimumTouchTarget, widthClass.name)
    }
  }

  @Test
  fun aBoxKeepsTheSizeAskedForWhenItIsLargerThanATouchTargetOrAPointerDrivesTheScreen() {
    assertEquals(largerThanATouchTarget, WidthClass.Compact.targetBox(largerThanATouchTarget))
    assertEquals(smallerThanATouchTarget, WidthClass.Expanded.targetBox(smallerThanATouchTarget))
  }
}
