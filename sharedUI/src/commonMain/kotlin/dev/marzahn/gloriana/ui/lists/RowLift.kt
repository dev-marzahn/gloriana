package dev.marzahn.gloriana.ui.lists

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope

enum class Step(val by: Int) { Up(-1), Down(1) }

class Drop<K>(val key: K, val order: List<K>)

sealed interface Spoken<K> {
  val key: K

  class Lifted<K>(override val key: K) : Spoken<K>

  class Stepped<K>(override val key: K) : Spoken<K>
}

fun <K> List<K>.stepped(key: K, step: Step): List<K>? {
  val from = indexOf(key)
  val to = from + step.by
  return if (from < 0 || to !in indices) null else toMutableList().apply { add(to, removeAt(from)) }
}

@Stable
class RowLift<K>(private val places: RowPlaces<K>, scope: CoroutineScope) {
  var lifted by mutableStateOf<K?>(null)
    private set
  var byKeys by mutableStateOf(false)
    private set
  var spoken by mutableStateOf<Spoken<K>?>(null)
    private set
  private var working by mutableStateOf<List<K>?>(null)
  private var liftedFrom: List<K> = emptyList()
  private val finger = FingerPlace(places)
  private val settle = Settle<K>(scope)

  val settling: K? get() = settle.key

  val dragging: Boolean get() = lifted != null && !byKeys

  fun shown(arranged: List<K>): List<K> = working ?: arranged

  fun arrangedChanged() {
    if (lifted == null) working = null
  }

  fun lift(key: K, arranged: List<K>, withKeys: Boolean) {
    lifted = key
    byKeys = withKeys
    liftedFrom = arranged
    working = arranged
    if (withKeys) spoken = Spoken.Lifted(key) else finger.start(key)
  }

  fun drag(dy: Float) {
    finger.moveBy(dy)
    followFinger()
  }

  fun step(step: Step) {
    val key = lifted ?: return
    working?.stepped(key, step)?.let {
      working = it
      places.keepScrollPosition()
      spoken = Spoken.Stepped(key)
    }
  }

  fun translation(key: K): Float = if (key == lifted && !byKeys) finger.offsetOf(key) else settle.offsetOf(key)

  fun drop(spec: AnimationSpec<Float>): Drop<K>? {
    val key = lifted ?: return null
    val order = working.orEmpty()
    val changed = order != liftedFrom
    if (!byKeys) settle.from(key, translation(key), spec)
    lifted = null
    if (!changed) working = null
    return Drop(key, order).takeIf { changed }
  }

  fun putBack() {
    lifted = null
    working = null
  }

  suspend fun scrollWhileDragging(edge: Float, fastestPerSecond: Float) {
    val band = EdgeBand(edge, fastestPerSecond)
    runEdgeScrollLoop({ dragging }) { dt ->
      val speed = lifted?.let { finger.edgeSpeed(it, band) } ?: 0f
      if (speed != 0f) {
        places.scrollBy(speed * dt)
        followFinger()
      }
    }
  }

  private fun followFinger() {
    val key = lifted ?: return
    val order = working ?: return
    finger.nextStep(order, key)?.let {
      working = order.stepped(key, it)
      places.keepScrollPosition()
    }
  }
}
