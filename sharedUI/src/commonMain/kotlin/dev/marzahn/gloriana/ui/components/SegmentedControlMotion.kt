package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.MotionSpring
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private val NeighbourPeek = ElizabethTokens.space32
internal val ChosenStart = VerticalAlignmentLine(::minOf)
internal val ChosenEnd = VerticalAlignmentLine(::maxOf)

private fun chosenSpan(line: (AlignmentLine) -> Int): HorizontalSpan? {
  val start = line(ChosenStart)
  return if (start == AlignmentLine.Unspecified) null else HorizontalSpan(start, line(ChosenEnd) - start)
}

private data class PlacedChoice<T, P>(val value: T, val place: P)

private suspend fun <T, P> StateFlow<PlacedChoice<T, P>?>.collectMoves(
  move: suspend (place: P, chosenAnew: Boolean) -> Unit,
) {
  var shown = value
  filterNotNull().collectLatest { choice ->
    val chosenAnew = shown != null && shown?.value != choice.value
    shown = choice
    move(choice.place, chosenAnew)
  }
}

private fun HorizontalSpan.toRect() = Rect(start.toFloat(), 0f, end.toFloat(), 0f)

private fun Rect.toSpan() = HorizontalSpan(left.roundToInt(), width.roundToInt())

internal class PillSlide<T> {
  private val placed = MutableStateFlow<PlacedChoice<T, HorizontalSpan>?>(null)
  private var pill by mutableStateOf<Animatable<Rect, AnimationVector4D>?>(null)
  private val travel = Animatable(0f)

  val notchStretch: Float get() = 1f + sin(travel.value.coerceIn(0f, 1f) * PI.toFloat())

  fun spanOr(chosen: HorizontalSpan?): HorizontalSpan? = pill?.value?.toSpan() ?: chosen

  fun Modifier.slidingTo(chosen: Segment<T>?): Modifier = onGloballyPositioned { track ->
    val span = chosenSpan(track::get)
    if (chosen != null && span != null) placed.value = PlacedChoice(chosen.value, span)
  }

  suspend fun follow(slide: MotionSpring?) = placed.collectMoves { span, chosenAnew ->
    val shown = pill
    travel.snapTo(0f)
    when {
      shown == null -> pill = Animatable(span.toRect(), Rect.VectorConverter)
      chosenAnew && slide != null -> coroutineScope {
        launch { travel.animateTo(1f, slide.spec()) }
        shown.animateTo(span.toRect(), slide.spec())
      }
      else -> shown.snapTo(span.toRect())
    }
  }
}

@Composable
internal fun <T> rememberPillSlide(): PillSlide<T> {
  val pill = remember { PillSlide<T>() }
  val spring = GlorianaTheme.motion.spatial.fast
  val reducedMotion = GlorianaTheme.reducedMotion
  LaunchedEffect(pill, spring, reducedMotion) { pill.follow(slide = if (reducedMotion) null else spring) }
  return pill
}

private data class ChoiceInStrip(
  val segment: HorizontalSpan,
  val withNeighbours: HorizontalSpan,
  val viewportWidth: Int,
  val maxScroll: Int,
) {
  fun scrollTarget(scrolled: Int): Int =
    scrollTargetForSpan(withNeighbours, segment, HorizontalSpan(scrolled, viewportWidth), maxScroll) ?: scrolled
}

internal class ChoiceReveal<T>(private val scroll: ScrollState, private val peekPx: Int) {
  private val placed = MutableStateFlow<PlacedChoice<T, ChoiceInStrip>?>(null)

  fun Modifier.revealing(segments: List<Segment<T>>, chosenIndex: Int): Modifier {
    fun choiceIn(trackWidth: Int, line: (AlignmentLine) -> Int): ChoiceInStrip? {
      val segment = chosenSpan(line)
      if (segment == null || scroll.viewportSize == 0) return null
      val from = if (chosenIndex == 0) 0 else (segment.start - peekPx).coerceAtLeast(0)
      val to = if (chosenIndex == segments.lastIndex) trackWidth else (segment.end + peekPx).coerceAtMost(trackWidth)
      return ChoiceInStrip(
        segment,
        withNeighbours = HorizontalSpan(from, to - from),
        viewportWidth = scroll.viewportSize,
        maxScroll = (trackWidth - scroll.viewportSize).coerceAtLeast(0),
      )
    }
    return layout { measurable, constraints ->
      val track = measurable.measure(constraints)
      layout(track.width, track.height) {
        val firstChoice = if (placed.value == null) choiceIn(track.width, track::get) else null
        track.placeRelative(firstChoice?.let { scroll.value - it.scrollTarget(scroll.value) } ?: 0, 0)
      }
    }.onGloballyPositioned { track ->
      choiceIn(track.size.width, track::get)?.let { onPlaced(PlacedChoice(segments[chosenIndex].value, it)) }
    }
  }

  private fun onPlaced(choice: PlacedChoice<T, ChoiceInStrip>) {
    if (placed.value == null) {
      scroll.dispatchRawDelta((choice.place.scrollTarget(scroll.value) - scroll.value).toFloat())
    }
    placed.value = choice
  }

  suspend fun follow(slide: AnimationSpec<Float>?) = placed.collectMoves { choice, chosenAnew ->
    val target = choice.scrollTarget(scroll.value)
    when {
      target == scroll.value -> Unit
      chosenAnew && slide != null -> scroll.animateScrollTo(target, slide)
      else -> scroll.scrollTo(target)
    }
  }
}

@Composable
internal fun <T> rememberChoiceReveal(scroll: ScrollState): ChoiceReveal<T> {
  val peekPx = with(LocalDensity.current) { NeighbourPeek.roundToPx() }
  val reveal = remember(scroll, peekPx) { ChoiceReveal<T>(scroll, peekPx) }
  val spring = GlorianaTheme.motion.spatial.default
  val reducedMotion = GlorianaTheme.reducedMotion
  LaunchedEffect(reveal, spring, reducedMotion) {
    reveal.follow(slide = if (reducedMotion) null else spring.specWithoutOvershoot())
  }
  return reveal
}
