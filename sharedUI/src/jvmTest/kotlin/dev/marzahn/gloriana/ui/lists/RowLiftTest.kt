package dev.marzahn.gloriana.ui.lists

import androidx.compose.animation.core.snap
import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val ROW = 100

@OptIn(ExperimentalCoroutinesApi::class)
class RowLiftTest {
  private val arranged = listOf(1, 2, 3)

  private object ImmediateFrames : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(0L)
  }

  private class StackedRows(var order: List<Int>) : RowPlaces<Int> {
    override val viewportStart: Int = 0
    override val viewportEnd: Int = ROW * 10
    var keptScroll: Int = 0

    override fun place(key: Int): RowPlace? =
      order.indexOf(key).takeIf { it >= 0 }?.let { RowPlace(it, it * ROW, ROW) }

    override fun keepScrollPosition() {
      keptScroll++
    }

    override suspend fun scrollBy(distance: Float) = Unit
  }

  private val rows = StackedRows(arranged)

  private val lift = RowLift(rows, CoroutineScope(UnconfinedTestDispatcher() + ImmediateFrames))

  @Test
  fun aStepMovesTheKeyOneSlotAndStopsAtTheEnds() {
    assertEquals(listOf(2, 1, 3), arranged.stepped(1, Step.Down))
    assertEquals(listOf(1, 3, 2), arranged.stepped(3, Step.Up))
    assertNull(arranged.stepped(1, Step.Up))
    assertNull(arranged.stepped(3, Step.Down))
    assertNull(arranged.stepped(9, Step.Down))
  }

  @Test
  fun keysStepTheLiftedRowAndDropItInItsNewPlace() {
    lift.lift(3, arranged, withKeys = true)
    repeat(3) { lift.step(Step.Up) }

    assertEquals(listOf(3, 1, 2), lift.shown(arranged))
    assertEquals(listOf(3, 1, 2), lift.drop(snap())?.order)
  }

  @Test
  fun droppingWhereItWasLiftedChangesNothing() {
    lift.lift(2, arranged, withKeys = true)
    lift.step(Step.Down)
    lift.step(Step.Up)

    assertNull(lift.drop(snap()))
    assertEquals(arranged, lift.shown(arranged))
  }

  @Test
  fun puttingBackRestoresTheArrangedOrder() {
    lift.lift(1, arranged, withKeys = true)
    lift.step(Step.Down)
    lift.putBack()

    assertNull(lift.lifted)
    assertEquals(arranged, lift.shown(arranged))
  }

  @Test
  fun draggingPastANeighboursMiddleSwapsWithItAndTheRowFollowsTheFinger() {
    lift.lift(1, arranged, withKeys = false)

    lift.drag(ROW / 2f - 1)
    assertEquals(arranged, lift.shown(arranged))

    lift.drag(2f)
    val swapped = listOf(2, 1, 3)
    assertEquals(swapped, lift.shown(arranged))
    assertEquals(1, rows.keptScroll)
    rows.order = swapped
    assertEquals(ROW / 2f + 1 - ROW, lift.translation(1))
    assertEquals(swapped, lift.drop(snap())?.order)
    assertNull(lift.settling)
    assertEquals(0f, lift.translation(1))
  }

  @Test
  fun edgeScrollSpeedScalesWithinTheEdgeZoneAndClampsAtFastest() {
    val span = ScrollSpan(0, 600)
    val band = EdgeBand(edge = 50f, fastestPerSecond = 1000f)
    fun speedAt(top: Float) = edgeScrollSpeed(top, size = 100, span = span, band = band)
    assertEquals(0f, speedAt(200f))
    assertEquals(500f, speedAt(475f))
    assertEquals(1000f, speedAt(560f))
    assertEquals(-500f, speedAt(25f))
    assertEquals(-1000f, speedAt(-20f))
  }

  @Test
  fun edgeScrollLoopCapsLongFrameDeltas() {
    val timestamps = ArrayDeque(listOf(0L, 16_000_000L, 216_000_000L))
    val clock = object : MonotonicFrameClock {
      override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(timestamps.removeFirst())
    }
    val dts = mutableListOf<Float>()
    runBlocking(clock) {
      runEdgeScrollLoop({ timestamps.isNotEmpty() }) { dts += it }
    }
    assertEquals(listOf(0.016f, 0.05f), dts)
  }
}
