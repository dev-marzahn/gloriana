package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

data class RowPlace(val index: Int, val offset: Int, val size: Int) {
  val middle: Float get() = offset + size / 2f
}

interface RowPlaces<K> {
  val viewportStart: Int
  val viewportEnd: Int

  fun place(key: K): RowPlace?

  fun keepScrollPosition()

  suspend fun scrollBy(distance: Float)
}

internal class RowHandles<K> {
  private var pressedPointer: PointerId? = null
  private var pressedKey: K? = null

  fun markPressed(pointerId: PointerId, key: K) {
    pressedPointer = pointerId
    pressedKey = key
  }

  fun takePressed(pointerId: PointerId): K? {
    val key = pressedKey.takeIf { pressedPointer == pointerId }
    if (pressedPointer == pointerId) {
      pressedPointer = null
      pressedKey = null
    }
    return key
  }
}

internal class LazyRowPlaces(
  private val listState: LazyListState,
  private val keyOf: (Uuid) -> Any,
) : RowPlaces<Uuid> {
  override val viewportStart: Int get() = listState.layoutInfo.viewportStartOffset

  override val viewportEnd: Int get() = listState.layoutInfo.viewportEndOffset

  override fun place(key: Uuid): RowPlace? {
    val wanted = keyOf(key)
    return listState.layoutInfo.visibleItemsInfo
      .firstOrNull { it.key == wanted }
      ?.let { RowPlace(it.index, it.offset, it.size) }
  }

  override fun keepScrollPosition() {
    listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
  }

  fun keyAt(viewportY: Float, keys: List<Uuid>): Uuid? {
    val contentY = viewportY + listState.layoutInfo.viewportStartOffset
    val hit = listState.layoutInfo.visibleItemsInfo
      .firstOrNull { contentY >= it.offset && contentY < it.offset + it.size }
      ?.key ?: return null
    return keys.firstOrNull { keyOf(it) == hit }
  }

  override suspend fun scrollBy(distance: Float) {
    listState.scrollBy(distance)
  }
}

@Stable
class ScrollViewport(val scroll: ScrollState) {
  private var coordinates: LayoutCoordinates? = null

  var height by mutableIntStateOf(0)
    private set

  private var topInsetProvider by mutableStateOf<() -> Int>({ 0 })

  val topInset: Int get() = topInsetProvider()

  internal fun bindTopInset(provider: () -> Int) {
    topInsetProvider = provider
  }

  val modifier: Modifier = Modifier.onGloballyPositioned {
    coordinates = it
    height = it.size.height
  }

  internal fun topOf(row: LayoutCoordinates): Int? =
    coordinates?.takeIf { it.isAttached }?.localPositionOf(row, Offset.Zero)?.y?.roundToInt()
}

@Composable
fun rememberScrollViewport(): ScrollViewport {
  val scroll = rememberScrollState()
  return remember(scroll) { ScrollViewport(scroll) }
}

@Stable
class ColumnRowPlaces<K>(private val viewport: ScrollViewport) : RowPlaces<K> {
  private class Placed(val top: Int, val size: Int)

  private val rows = mutableStateMapOf<K, Placed>()

  override val viewportStart: Int get() = viewport.topInset

  override val viewportEnd: Int get() = viewport.height

  override fun place(key: K): RowPlace? = rows[key]?.let { row ->
    RowPlace(rows.values.count { it.top < row.top }, row.top, row.size)
  }

  override fun keepScrollPosition() = Unit

  override suspend fun scrollBy(distance: Float) {
    viewport.scroll.scrollBy(distance)
  }

  internal fun recordRow(key: K, coordinates: LayoutCoordinates) {
    viewport.topOf(coordinates)?.let { top ->
      val known = rows[key]
      if (known?.top != top || known.size != coordinates.size.height) rows[key] = Placed(top, coordinates.size.height)
    }
  }

  fun keep(keys: List<K>) {
    rows.keys.retainAll(keys.toSet())
  }
}

fun <K> Modifier.trackRow(places: ColumnRowPlaces<K>, key: K): Modifier =
  onGloballyPositioned { coordinates -> places.recordRow(key, coordinates) }
