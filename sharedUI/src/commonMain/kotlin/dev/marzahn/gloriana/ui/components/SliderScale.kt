package dev.marzahn.gloriana.ui.components

import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val PAGES_PER_RANGE = 10
private const val HUNDREDTHS_PER_UNIT = 100

enum class SliderStep(val perUnit: Int) {
  Whole(1),
  Hundredth(HUNDREDTHS_PER_UNIT),
  ;

  val size: Double get() = 1.0 / perUnit
}

data class SliderScale(val range: ClosedFloatingPointRange<Double>, val step: SliderStep) {
  init {
    require(range.endInclusive > range.start)
  }

  private val span: Double get() = range.endInclusive - range.start

  private val page: Double get() = onGrid(span / PAGES_PER_RANGE).coerceAtLeast(step.size)

  val stepsBetweenEnds: Int get() = (span * step.perUnit).roundToInt() - 1

  fun holds(value: Double): Boolean = value in range

  fun snapped(raw: Double): Double = onGrid(raw.coerceIn(range)).coerceIn(range)

  fun fraction(value: Double): Float = ((value.coerceIn(range) - range.start) / span).toFloat()

  fun atFraction(fraction: Float): Double = snapped(range.start + fraction.coerceIn(0f, 1f) * span)

  fun moved(value: Double?, move: SliderMove): Double =
    if (value == null) movedFromNotSent(move) else movedFromValue(value.coerceIn(range), move)

  private fun movedFromValue(at: Double, move: SliderMove): Double = when (move) {
    SliderMove.StepUp -> snapped(at + step.size)
    SliderMove.StepDown -> snapped(at - step.size)
    SliderMove.PageUp -> snapped(at + page)
    SliderMove.PageDown -> snapped(at - page)
    SliderMove.ToStart -> range.start
    SliderMove.ToTop -> range.endInclusive
  }

  private fun movedFromNotSent(move: SliderMove): Double = when (move) {
    SliderMove.StepUp, SliderMove.StepDown, SliderMove.ToStart, SliderMove.PageDown -> range.start
    SliderMove.PageUp -> snapped(range.start + page)
    SliderMove.ToTop -> range.endInclusive
  }

  private fun onGrid(raw: Double): Double = (raw * step.perUnit).roundToLong().toDouble() / step.perUnit
}

enum class SliderMove { StepUp, StepDown, PageUp, PageDown, ToStart, ToTop }
