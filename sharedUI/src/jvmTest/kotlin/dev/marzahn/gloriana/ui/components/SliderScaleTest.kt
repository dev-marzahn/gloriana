package dev.marzahn.gloriana.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

class SliderScaleTest {
  private val temperature = SliderScale(0.0..2.0, SliderStep.Hundredth)
  private val topK = SliderScale(1.0..50.0, SliderStep.Whole)

  @Test
  fun valuesSnapToHundredthsWithoutFloatingPointNoise() {
    assertEquals(0.3, temperature.snapped(0.299999))
    assertEquals(0.07, temperature.moved(0.06, SliderMove.StepUp))
    assertEquals(2.0, temperature.snapped(9.0))
  }

  @Test
  fun stepDownAtFirstValueClampsAndArrowsOrHomeFromNotSentGiveFirstValue() {
    assertEquals(0.0, temperature.moved(0.0, SliderMove.StepDown))
    assertEquals(0.0, temperature.moved(null, SliderMove.StepUp))
    assertEquals(0.0, temperature.moved(null, SliderMove.StepDown))
    assertEquals(0.0, temperature.moved(null, SliderMove.ToStart))
    assertEquals(1.0, topK.moved(null, SliderMove.StepUp))
    assertEquals(1.0, topK.moved(null, SliderMove.StepDown))
    assertEquals(1.0, topK.moved(1.0, SliderMove.StepDown))
  }

  @Test
  fun pagesMoveATenthOfTheRangeOnTheGrid() {
    assertEquals(0.7, temperature.moved(0.5, SliderMove.PageUp))
    assertEquals(11.0, topK.moved(6.0, SliderMove.PageUp))
    assertEquals(2.0, temperature.moved(1.9, SliderMove.PageUp))
    assertEquals(0.0, temperature.moved(0.0, SliderMove.PageDown))
  }

  @Test
  fun homeGoesToStartAndEndGoesToTop() {
    assertEquals(0.0, temperature.moved(1.2, SliderMove.ToStart))
    assertEquals(2.0, temperature.moved(null, SliderMove.ToTop))
  }

  @Test
  fun anOutOfRangeValueMovesFromTheNearestEnd() {
    val anthropicTemperature = SliderScale(0.0..1.0, SliderStep.Hundredth)
    assertEquals(0.99, anthropicTemperature.moved(1.5, SliderMove.StepDown))
    assertEquals(1.0, anthropicTemperature.moved(1.5, SliderMove.StepUp))
  }

  @Test
  fun stepsBetweenEndsCountTheInnerStops() {
    assertEquals(199, temperature.stepsBetweenEnds)
    assertEquals(48, topK.stepsBetweenEnds)
  }
}
