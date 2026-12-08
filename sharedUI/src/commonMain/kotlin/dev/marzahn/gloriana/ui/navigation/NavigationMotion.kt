package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookMotion

private val PushDistance = 30.dp
private val DetailRiseDistance = 16.dp
private const val FADE_THROUGH_SCALE = 0.96f

internal fun noMotion(): ContentTransform = ContentTransform(
  targetContentEnter = EnterTransition.None,
  initialContentExit = fadeOut(snap()),
  targetContentZIndex = 1f,
)

internal fun stillUnderGesture(): ContentTransform = ContentTransform(
  targetContentEnter = EnterTransition.None,
  initialContentExit = ExitTransition.None,
  targetContentZIndex = -1f,
)

internal fun fadeThrough(motion: LookMotion, reducedMotion: Boolean): ContentTransform =
  if (reducedMotion) {
    noMotion()
  } else {
    (fadeIn(motion.fadeThroughIn.tween()) + scaleIn(motion.fadeThroughIn.tween(), initialScale = FADE_THROUGH_SCALE))
      .togetherWith(fadeOut(motion.fadeThroughOut.tween()))
  }

internal class PushTransitions(
  distancePx: Int,
  direction: LayoutDirection,
  private val motion: LookMotion,
  private val reducedMotion: Boolean,
) {
  private val towardEnd = if (direction == LayoutDirection.Ltr) distancePx else -distancePx
  private val linearSlide: FiniteAnimationSpec<IntOffset> =
    tween(motion.navigate.durationMillis, easing = LinearEasing)
  private val linearFadeOut: FiniteAnimationSpec<Float> =
    tween(motion.fadeThroughOut.durationMillis, easing = LinearEasing)
  private val linearFadeIn: FiniteAnimationSpec<Float> = tween(
    durationMillis = motion.fadeThroughIn.durationMillis,
    delayMillis = motion.fadeThroughIn.delayMillis,
    easing = LinearEasing,
  )

  fun forward(): ContentTransform = axisX(
    directionSign = 1,
    slideSpec = motion.navigate.tween(),
    fadeInSpec = motion.fadeThroughIn.tween(),
    fadeOutSpec = motion.fadeThroughOut.tween(),
  )

  fun backward(): ContentTransform = axisX(
    directionSign = -1,
    slideSpec = motion.navigate.tween(),
    fadeInSpec = motion.fadeThroughIn.tween(),
    fadeOutSpec = motion.fadeThroughOut.tween(),
  )

  fun scrubbedBackward(): ContentTransform = if (reducedMotion) {
    stillUnderGesture()
  } else {
    axisX(
      directionSign = -1,
      slideSpec = linearSlide,
      fadeInSpec = linearFadeIn,
      fadeOutSpec = linearFadeOut,
    )
  }

  private fun axisX(
    directionSign: Int,
    slideSpec: FiniteAnimationSpec<IntOffset>,
    fadeInSpec: FiniteAnimationSpec<Float>,
    fadeOutSpec: FiniteAnimationSpec<Float>,
  ): ContentTransform = if (reducedMotion) {
    noMotion()
  } else {
    val shift = towardEnd * directionSign
    (slideInHorizontally(slideSpec) { shift } + fadeIn(fadeInSpec)) togetherWith
      (slideOutHorizontally(slideSpec) { -shift } + fadeOut(fadeOutSpec))
  }
}

internal enum class DetailPaneMove { Switch, Push, Back }

internal class DetailPaneTransitions(
  private val push: PushTransitions,
  private val risePx: Int,
  private val motion: LookMotion,
  private val reducedMotion: Boolean,
) {
  fun move(initial: List<NavEntry<NavKey>>, target: List<NavEntry<NavKey>>): DetailPaneMove = when {
    initial.isNotEmpty() && target.size > initial.size && target.startsWithKeysOf(initial) -> DetailPaneMove.Push
    target.isNotEmpty() && target.size < initial.size && initial.startsWithKeysOf(target) -> DetailPaneMove.Back
    else -> DetailPaneMove.Switch
  }

  fun between(initial: List<NavEntry<NavKey>>, target: List<NavEntry<NavKey>>): ContentTransform =
    if (reducedMotion) {
      noMotion()
    } else {
      when (move(initial, target)) {
        DetailPaneMove.Push -> push.forward()
        DetailPaneMove.Back -> push.backward()
        DetailPaneMove.Switch ->
          (fadeIn(motion.fadeThroughIn.tween()) + slideInVertically(motion.fadeThroughIn.tween()) { risePx })
            .togetherWith(fadeOut(motion.fadeThroughOut.tween()))
      }
    }

  private fun List<NavEntry<NavKey>>.startsWithKeysOf(prefix: List<NavEntry<NavKey>>): Boolean =
    prefix.indices.all { index -> this[index].contentKey == prefix[index].contentKey }
}

@Composable
internal fun rememberPushTransitions(): PushTransitions {
  val distancePx = with(LocalDensity.current) { PushDistance.roundToPx() }
  val direction = LocalLayoutDirection.current
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  return remember(distancePx, direction, motion, reducedMotion) {
    PushTransitions(distancePx, direction, motion, reducedMotion)
  }
}

@Composable
internal fun rememberDetailPaneTransitions(): DetailPaneTransitions {
  val push = rememberPushTransitions()
  val risePx = with(LocalDensity.current) { DetailRiseDistance.roundToPx() }
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  return remember(push, risePx, motion, reducedMotion) {
    DetailPaneTransitions(push, risePx, motion, reducedMotion)
  }
}
