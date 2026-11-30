package dev.marzahn.gloriana.ui.components

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SwipeClosesTest {
  private val fling = 125f

  @Test
  fun `without a fling, half the width or more closes and less settles back`() {
    assertTrue(swipeCloses(closedFraction = 0.5f, velocityTowardEdge = 0f, fling))
    assertTrue(swipeCloses(closedFraction = 0.9f, velocityTowardEdge = 100f, fling))
    assertFalse(swipeCloses(closedFraction = 0.49f, velocityTowardEdge = 0f, fling))
    assertFalse(swipeCloses(closedFraction = 0.2f, velocityTowardEdge = -100f, fling))
  }

  @Test
  fun `a fling toward the edge closes from any position`() {
    assertTrue(swipeCloses(closedFraction = 0.05f, velocityTowardEdge = fling, fling))
  }

  @Test
  fun `a fling away from the edge settles back from any position`() {
    assertFalse(swipeCloses(closedFraction = 0.95f, velocityTowardEdge = -fling, fling))
  }
}
