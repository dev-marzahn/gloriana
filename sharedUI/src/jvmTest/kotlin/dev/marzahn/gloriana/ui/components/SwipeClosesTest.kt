package dev.marzahn.gloriana.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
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

  @Test
  fun `the finger's speed is measured over its last fifth of a second`() {
    val speed = FingerSpeed()
    speed.add(millis = 0, x = 0f)
    speed.add(millis = 100, x = 500f)
    speed.add(millis = 200, x = 600f)
    speed.add(millis = 300, x = 700f)

    assertEquals(1_000f, speed.perSecond())
  }

  @Test
  fun `with touch events far apart, the speed runs from the newest touch a fifth of a second before the last`() {
    val speed = FingerSpeed()
    speed.add(millis = 0, x = 0f)
    speed.add(millis = 250, x = 320f)
    speed.add(millis = 500, x = 460f)

    assertEquals(560f, speed.perSecond())
  }

  @Test
  fun `a finger held still before it lifts has no speed`() {
    val speed = FingerSpeed()
    speed.add(millis = 0, x = 0f)
    speed.add(millis = 40, x = 300f)
    speed.add(millis = 440, x = 300f)

    assertEquals(0f, speed.perSecond())
  }

  @Test
  fun `a fast drag that stops briefly before the lift has no speed`() {
    val speed = FingerSpeed()
    speed.add(millis = 0, x = 0f)
    speed.add(millis = 60, x = 283f)
    speed.add(millis = 210, x = 283f)

    assertEquals(0f, speed.perSecond())
  }

  @Test
  fun `a pause shorter than a stop keeps the speed`() {
    val speed = FingerSpeed()
    speed.add(millis = 0, x = 0f)
    speed.add(millis = 100, x = 300f)
    speed.add(millis = 150, x = 300f)

    assertEquals(2_000f, speed.perSecond())
  }

  @Test
  fun `a single touch has no speed`() {
    val speed = FingerSpeed()
    speed.add(millis = 0, x = 120f)

    assertEquals(0f, speed.perSecond())
  }
}
