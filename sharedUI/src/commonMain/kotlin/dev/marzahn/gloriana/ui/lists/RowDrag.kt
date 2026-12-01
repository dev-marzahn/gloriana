package dev.marzahn.gloriana.ui.lists

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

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

  fun edgeSpeed(key: K, edge: Float, fastest: Float): Float {
    val row = places.place(key) ?: return 0f
    val pastEnd = anchor + row.size - (places.viewportEnd - edge)
    val pastStart = places.viewportStart + edge - anchor
    return when {
      pastEnd > 0 -> fastest * (pastEnd / edge).coerceAtMost(1f)
      pastStart > 0 -> -fastest * (pastStart / edge).coerceAtMost(1f)
      else -> 0f
    }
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
