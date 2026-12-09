package dev.marzahn.gloriana.ui.lists

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val NANOS_PER_SECOND = 1_000_000_000f
private const val MAX_FRAME_SECONDS = 0.05f

internal class ScrollSpan(val start: Int, val end: Int)

internal class EdgeBand(val edge: Float, val fastestPerSecond: Float)

internal fun edgeScrollSpeed(top: Float, size: Int, span: ScrollSpan, band: EdgeBand): Float {
  val pastEnd = top + size - (span.end - band.edge)
  val pastStart = span.start + band.edge - top
  return when {
    pastEnd > 0 -> band.fastestPerSecond * (pastEnd / band.edge).coerceAtMost(1f)
    pastStart > 0 -> -band.fastestPerSecond * (pastStart / band.edge).coerceAtMost(1f)
    else -> 0f
  }
}

internal suspend fun runEdgeScrollLoop(active: () -> Boolean, step: suspend (Float) -> Unit) {
  var lastFrame = withFrameNanos { it }
  while (active()) {
    val now = withFrameNanos { it }
    val dt = ((now - lastFrame) / NANOS_PER_SECOND).coerceIn(0f, MAX_FRAME_SECONDS)
    lastFrame = now
    if (dt > 0f) step(dt)
  }
}

@Stable
internal class FingerPlace<K>(private val places: RowPlaces<K>) {
  private var anchor by mutableFloatStateOf(0f)
  private var awaitedIndex: Int? = null

  fun start(key: K) {
    anchor = places.place(key)?.offset?.toFloat() ?: 0f
    awaitedIndex = null
  }

  fun moveBy(dy: Float) {
    anchor += dy
  }

  fun offsetOf(key: K): Float = places.place(key)?.let { anchor - it.offset } ?: 0f

  fun edgeSpeed(key: K, band: EdgeBand): Float {
    val row = places.place(key) ?: return 0f
    return edgeScrollSpeed(anchor, row.size, ScrollSpan(places.viewportStart, places.viewportEnd), band)
  }

  fun nextStep(order: List<K>, key: K): Step? {
    val row = places.place(key)?.takeIf { awaitedIndex == null || awaitedIndex == it.index } ?: return null
    awaitedIndex = null
    return stepToward(order, key, row)?.also { awaitedIndex = row.index + it.by }
  }

  private fun stepToward(order: List<K>, key: K, row: RowPlace): Step? {
    val at = order.indexOf(key)
    val below = order.getOrNull(at + 1)?.let(places::place)
    val above = order.getOrNull(at - 1)?.let(places::place)
    return when {
      below != null && anchor + row.size > below.middle -> Step.Down
      above != null && anchor < above.middle -> Step.Up
      else -> null
    }
  }
}

@Stable
internal class Settle<K>(private val scope: CoroutineScope) {
  var key by mutableStateOf<K?>(null)
    private set
  private val offset = Animatable(0f)

  fun offsetOf(row: K): Float = if (row == key) offset.value else 0f

  fun from(row: K, start: Float, spec: AnimationSpec<Float>) {
    key = row
    scope.launch {
      offset.snapTo(start)
      offset.animateTo(0f, spec)
      if (key == row) key = null
    }
  }
}
