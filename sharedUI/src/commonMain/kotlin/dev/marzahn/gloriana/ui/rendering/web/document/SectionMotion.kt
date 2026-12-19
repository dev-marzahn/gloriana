package dev.marzahn.gloriana.ui.rendering.web.document

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import dev.marzahn.gloriana.ui.theme.LookMotion

private const val EASING_STOPS = 32
private const val NANOS_PER_MILLI = 1_000_000L

data class CssEasing(val durationMs: Long, val stops: List<Float>) {
  val css: String get() = "${durationMs}ms linear(${stops.joinToString(",") { CssNumber.thousandths(it) }})"

  fun at(fraction: Float): Float {
    val position = fraction.coerceIn(0f, 1f) * stops.lastIndex
    val index = position.toInt().coerceAtMost(stops.lastIndex - 1)
    return stops[index] + (stops[index + 1] - stops[index]) * (position - index)
  }

  companion object {
    fun of(spec: FiniteAnimationSpec<Float>): CssEasing {
      val animation = TargetBasedAnimation(spec, Float.VectorConverter, 0f, 1f)
      val nanos = animation.durationNanos
      val stops = (0..EASING_STOPS).map { step -> animation.getValueFromNanos(nanos * step / EASING_STOPS) }
      return CssEasing(nanos / NANOS_PER_MILLI, stops)
    }
  }
}

data class SectionMotion(val spatial: CssEasing, val effects: CssEasing) {
  companion object {
    fun of(motion: LookMotion): SectionMotion = SectionMotion(
      spatial = CssEasing.of(motion.spatial.default.spec()),
      effects = CssEasing.of(motion.fade { default }),
    )
  }
}
