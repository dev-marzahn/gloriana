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

  fun moved(value: Double?, move: SliderMove): Double? {
    if (value == null) return movedFromNotSent(move)
    val at = value.coerceIn(range)
    val atStart = at <= range.start
    return when (move) {
      SliderMove.StepUp -> snapped(at + step.size)
      SliderMove.StepDown -> if (atStart) null else snapped(at - step.size)
      SliderMove.PageUp -> snapped(at + page)
      SliderMove.PageDown -> if (atStart) null else snapped(at - page)
      SliderMove.ToNotSent -> null
      SliderMove.ToTop -> range.endInclusive
    }
  }

  private fun movedFromNotSent(move: SliderMove): Double? = when (move) {
    SliderMove.StepUp -> range.start
    SliderMove.PageUp -> snapped(range.start + page)
    SliderMove.ToTop -> range.endInclusive
    SliderMove.StepDown, SliderMove.PageDown, SliderMove.ToNotSent -> null
  }

  private fun onGrid(raw: Double): Double = (raw * step.perUnit).roundToLong().toDouble() / step.perUnit
}

enum class SliderMove { StepUp, StepDown, PageUp, PageDown, ToNotSent, ToTop }
