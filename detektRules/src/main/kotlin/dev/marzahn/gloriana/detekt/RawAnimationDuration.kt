package dev.marzahn.gloriana.detekt

import dev.detekt.api.Config
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression

class RawAnimationDuration(config: Config) : Rule(
  config,
  "Animations run on the theme's springs, so every screen moves with the shared design system's motion.",
) {
  override fun visitCallExpression(expression: KtCallExpression) {
    super.visitCallExpression(expression)
    val timed = when (expression.calleeName()) {
      in durationSpecs -> true
      in delayableSnaps -> expression.valueArguments.isNotEmpty()
      else -> false
    }
    if (timed && expression.isTopLevelCall()) report(expression, MESSAGE)
  }

  companion object {
    const val NAME = "RawAnimationDuration"
    private const val MESSAGE =
      "A timed animation: use a GlorianaTheme.motion spring (spatial or effects; fast, default or slow) instead."
    private val durationSpecs = setOf(
      "tween", "TweenSpec", "keyframes", "KeyframesSpec", "keyframesWithSpline", "KeyframesWithSplineSpec",
    )
    private val delayableSnaps = setOf("snap", "SnapSpec")
  }
}
