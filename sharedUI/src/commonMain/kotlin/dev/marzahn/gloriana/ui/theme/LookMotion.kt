package dev.marzahn.gloriana.ui.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Immutable

@Immutable
data class MotionToken(val durationMillis: Int, val easing: Easing) {
  fun <T> tween(): TweenSpec<T> = tween(durationMillis, easing = easing)
}

@Immutable
data class SpringToken(val dampingRatio: Float, val stiffness: Float) {
  fun <T> spec(): SpringSpec<T> = spring(dampingRatio = dampingRatio, stiffness = stiffness)
}

@Immutable
data class LookMotion(
  val standard: MotionToken,
  val enter: MotionToken,
  val exit: MotionToken,
  val emphasized: MotionToken,
  val scheme: MotionScheme,
  val screen: SpringToken,
) {
  fun <T> spatialFast(): FiniteAnimationSpec<T> = scheme.fastSpatialSpec()

  fun <T> spatial(): FiniteAnimationSpec<T> = scheme.defaultSpatialSpec()

  fun <T> screen(): SpringSpec<T> = screen.spec()

  fun <T> effectsFast(): FiniteAnimationSpec<T> = scheme.fastEffectsSpec()

  fun <T> effects(): FiniteAnimationSpec<T> = scheme.defaultEffectsSpec()
}
