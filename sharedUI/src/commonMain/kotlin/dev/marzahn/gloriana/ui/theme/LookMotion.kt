package dev.marzahn.gloriana.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlin.time.Duration

@Immutable
data class MotionSpring(val dampingRatio: Float, val stiffness: Float, val mayOvershoot: Boolean) {
  fun <T> spec(visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
    if (mayOvershoot) springSpec(visibilityThreshold) else specWithoutOvershoot(visibilityThreshold)

  fun <T> specWithoutOvershoot(visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
    NoOvershootSpec(springSpec(visibilityThreshold))

  private fun <T> springSpec(visibilityThreshold: T?): SpringSpec<T> =
    spring(dampingRatio = dampingRatio, stiffness = stiffness, visibilityThreshold = visibilityThreshold)
}

@Immutable
data class MotionSprings(val fast: MotionSpring, val default: MotionSpring, val slow: MotionSpring)

@Immutable
data class LookMotion(
  val spatial: MotionSprings,
  val effects: MotionSprings,
  val settleBounds: Dp,
  val settleAlpha: Float,
  val snackbarTimeout: Duration,
) {
  val scheme: MotionScheme = SpringMotionScheme(this)

  fun fade(pace: MotionSprings.() -> MotionSpring): FiniteAnimationSpec<Float> = effects.pace().spec(settleAlpha)

  fun boundsSettleThreshold(density: Density): Rect {
    val px = with(density) { settleBounds.toPx() }
    return Rect(px, px, px, px)
  }
}

private class SpringMotionScheme(private val motion: LookMotion) : MotionScheme {
  override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = motion.spatial.fast.spec()

  override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = motion.spatial.default.spec()

  override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = motion.spatial.slow.spec()

  override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = motion.effects.fast.spec()

  override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = motion.effects.default.spec()

  override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = motion.effects.slow.spec()
}
