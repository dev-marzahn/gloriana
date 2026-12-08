package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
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
import androidx.navigation3.ui.NavDisplay
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookMotion

private val DetailRiseDistance = 24.dp
private const val FADE_AND_SCALE_INITIAL = 0.92f
private const val SCRUB_DURATION_MILLIS = 400
private const val PARALLAX_DIVISOR = 4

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

internal val ContainerEntryMetadata: Map<String, Any> =
  NavDisplay.transitionSpec { EnterTransition.None togetherWith ExitTransition.None } +
    NavDisplay.popTransitionSpec { EnterTransition.None togetherWith ExitTransition.None } +
    NavDisplay.predictivePopTransitionSpec { EnterTransition.None togetherWith ExitTransition.None }

internal fun fadeAndScale(motion: LookMotion, reducedMotion: Boolean): ContentTransform =
  if (reducedMotion) {
    noMotion()
  } else {
    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = FADE_AND_SCALE_INITIAL))
      .togetherWith(fadeOut(motion.effectsFast()))
  }

internal fun barEnter(motion: LookMotion, reducedMotion: Boolean): EnterTransition =
  if (reducedMotion) {
    EnterTransition.None
  } else {
    slideInVertically(motion.screen()) { it } + expandVertically(motion.screen())
  }

internal fun barExit(motion: LookMotion, reducedMotion: Boolean): ExitTransition =
  if (reducedMotion) {
    ExitTransition.None
  } else {
    slideOutVertically(motion.screen()) { it } + shrinkVertically(motion.screen())
  }

internal class PushTransitions(
  direction: LayoutDirection,
  private val motion: LookMotion,
  private val reducedMotion: Boolean,
) {
  private val ltr = direction == LayoutDirection.Ltr
  private val linearSlide: FiniteAnimationSpec<IntOffset> = tween(SCRUB_DURATION_MILLIS, easing = LinearEasing)

  fun forward(): ContentTransform = if (reducedMotion) {
    noMotion()
  } else {
    slideInHorizontally(motion.screen()) { full(it) } togetherWith
      slideOutHorizontally(motion.screen()) { -quarter(it) }
  }

  fun backward(): ContentTransform = backwardSlide(motion.screen())

  fun scrubbedBackward(): ContentTransform = if (reducedMotion) {
    stillUnderGesture()
  } else {
    backwardSlide(linearSlide)
  }

  private fun backwardSlide(spec: FiniteAnimationSpec<IntOffset>): ContentTransform = if (reducedMotion) {
    noMotion()
  } else {
    ContentTransform(
      targetContentEnter = slideInHorizontally(spec) { -quarter(it) },
      initialContentExit = slideOutHorizontally(spec) { full(it) },
      targetContentZIndex = -1f,
    )
  }

  private fun full(width: Int): Int = if (ltr) width else -width

  private fun quarter(width: Int): Int = full(width) / PARALLAX_DIVISOR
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
          (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { risePx })
            .togetherWith(fadeOut(motion.effectsFast()))
      }
    }

  private fun List<NavEntry<NavKey>>.startsWithKeysOf(prefix: List<NavEntry<NavKey>>): Boolean =
    prefix.indices.all { index -> this[index].contentKey == prefix[index].contentKey }
}

@Composable
internal fun rememberPushTransitions(): PushTransitions {
  val direction = LocalLayoutDirection.current
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  return remember(direction, motion, reducedMotion) {
    PushTransitions(direction, motion, reducedMotion)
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
