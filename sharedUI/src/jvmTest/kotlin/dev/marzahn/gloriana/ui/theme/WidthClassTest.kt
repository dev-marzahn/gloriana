package dev.marzahn.gloriana.ui.theme

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class WidthClassTest {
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
  fun effectiveTouchTargetIs48dpOnTouchWidthsAndZeroOnExpanded() {
    assertEquals(48.dp, WidthClass.Compact.effectiveTouchTarget)
    assertEquals(48.dp, WidthClass.Medium.effectiveTouchTarget)
    assertEquals(0.dp, WidthClass.Expanded.effectiveTouchTarget)
  }

  @Test
  fun targetBoxTakesTheLargerOfMinAndEffectiveTouchTarget() {
    assertEquals(48.dp, WidthClass.Compact.targetBox(32.dp))
    assertEquals(56.dp, WidthClass.Compact.targetBox(56.dp))
    assertEquals(32.dp, WidthClass.Expanded.targetBox(32.dp))
  }
}
