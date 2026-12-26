package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.storage.MoveResult
import dev.marzahn.gloriana.logic.storage.Place
import dev.marzahn.gloriana.logic.storage.Reordering
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.OnReselect
import dev.marzahn.gloriana.ui.navigation.ReorderControl
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.TitleControls
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.reorder_move_row
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val KIND = "rows"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ReorderableListTest {
  private object NeverMoves : Reordering {
    override suspend fun move(id: Uuid, to: Place): MoveResult = awaitCancellation()
  }

  private val ids = List(2) { Uuid.random() }

  private val identity = RowIdentity<Uuid>(id = { it }, name = { it.toString() })

  @Composable
  private fun rememberMoves(): UserOrderMoves<Uuid> {
    val scope = rememberCoroutineScope()
    return remember { UserOrderMoves(scope, NeverMoves, MutableStateFlow(ids)) { it } }
  }

  @Composable
  private fun Shown(content: @Composable () -> Unit) {
    GlorianaTheme(WidthClass.of(1200.dp)) {
      CompositionLocalProvider(LocalShellNavigator provides rememberShellNavigator(Destination.Library), content)
    }
  }

  @Test
  fun reorderingGoesOnWhileAnyRowShowsAndEndsWhenTheListHasNoRows() = runComposeUiTest {
    var rows by mutableStateOf(ids)
    var list: ReorderableList? = null
    var control: ReorderControl? = null
    setContent {
      Shown {
        val shown = rememberReorderableList(rememberMoves()) { it }
        list = shown
        control = shown.control(KIND, rows.size)
        ReorderableColumn(shown, rows, identity, PaddingValues()) {
          reorderableRows { row, _ -> Text(row.toString()) }
        }
      }
    }

    runOnIdle { checkNotNull(control).onStart() }
    rows = ids.take(1)
    runOnIdle { assertTrue(assertNotNull(control).active) }
    rows = emptyList()
    runOnIdle { assertNull(control) }
    rows = ids

    runOnIdle { assertFalse(checkNotNull(list).active) }
  }

  @Test
  fun eachTapOnTheShownTabEndsReorderingAndResetsTheListAroundIt() = runComposeUiTest {
    var resets = 0
    lateinit var navigator: ShellNavigator
    lateinit var list: ReorderableList
    setContent {
      Shown {
        navigator = LocalShellNavigator.current
        OnReselect(Destination.Library) { resets++ }
        list = rememberReorderableList(rememberMoves()) { it }
      }
    }

    repeat(2) { tapsBefore ->
      runOnIdle { checkNotNull(list.control(KIND, ids.size)).onStart() }
      runOnIdle { assertTrue(list.active) }
      runOnIdle { navigator.select(Destination.Library) }
      runOnIdle {
        assertFalse(list.active)
        assertEquals(tapsBefore + 1, resets)
      }
    }
  }

  @Test
  fun aRowIsFoundAfterEveryItemListedAboveIt()= runComposeUiTest {
    var list: ReorderableList? = null
    setContent {
      Shown {
        val shown = rememberReorderableList(rememberMoves()) { it }
        list = shown
        ReorderableColumn(shown, ids, identity, PaddingValues()) {
          stickyHeader(key = "header") { Text("header") }
          item(key = "note") { Text("note") }
          items(1, key = { "line" }) { Text("line") }
          reorderableRows { row, _ -> Text(row.toString()) }
        }
      }
    }

    runOnIdle { assertEquals(listOf(3, 4), ids.map(checkNotNull(list)::indexOf)) }
  }

  @Test
  fun theRowsAreListedOnceEachTimeTheListIsLaidOut() = runComposeUiTest {
    var listings = 0
    var rows by mutableStateOf(ids)
    setContent {
      Shown {
        val list = rememberReorderableList(rememberMoves()) { it }
        ReorderableColumn(list, rows, identity, PaddingValues()) {
          listings++
          reorderableRows { row, _ -> Text(row.toString()) }
        }
      }
    }
    runOnIdle { listings = 0 }

    rows = ids.reversed()

    runOnIdle { assertEquals(1, listings) }
  }

  private class InMemoryReordering(val stored: MutableStateFlow<List<Uuid>>) : Reordering {
    var moves = 0
      private set

    override suspend fun move(id: Uuid, to: Place): MoveResult {
      moves++
      val without = stored.value.filterNot { it == id }
      val at = when (to) {
        Place.Last -> without.size
        is Place.Before -> without.indexOf(to.id).takeIf { it >= 0 } ?: without.size
      }
      stored.value = without.toMutableList().apply { add(at, id) }
      return MoveResult.Moved
    }
  }

  private class RecordingHaptics : HapticFeedback {
    val performed = mutableListOf<HapticFeedbackType>()

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
      performed += hapticFeedbackType
    }
  }

  private class FifteenRows(
    val ids: List<Uuid>,
    val stored: MutableStateFlow<List<Uuid>>,
    val reordering: InMemoryReordering,
    val haptics: RecordingHaptics,
    val list: ReorderableList,
  )

  private fun ComposeUiTest.showFifteenRows(): FifteenRows {
    val many = List(15) { Uuid.random() }
    val names = many.withIndex().associate { (index, id) -> id to "Row $index" }
    val stored = MutableStateFlow(many)
    val reordering = InMemoryReordering(stored)
    val haptics = RecordingHaptics()
    val named = RowIdentity<Uuid>(id = { it }, name = { names.getValue(it) })
    var list: ReorderableList? = null
    var control: ReorderControl? = null
    setContent {
      Shown {
        CompositionLocalProvider(LocalHapticFeedback provides haptics) {
          val scope = rememberCoroutineScope()
          val moves = remember { UserOrderMoves(scope, reordering, stored) { it } }
          val stored by moves.arranged.collectAsStateWithLifecycle(StoredValue.Loading)
          val arranged = (stored as? StoredValue.Found)?.value ?: many
          val shown = rememberReorderableList(moves) { it }
          list = shown
          control = shown.control(KIND, arranged.size)
          Box(Modifier.size(360.dp, 360.dp)) {
            ReorderableColumn(shown, arranged, named, PaddingValues()) {
              reorderableRows { row, reorderRow ->
                Row(reorderRow.modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
                  reorderRow.avatar {}()
                  Text(names.getValue(row))
                }
              }
            }
          }
        }
      }
    }
    runOnIdle { checkNotNull(control).onStart() }
    waitForIdle()
    return FifteenRows(many, stored, reordering, haptics, checkNotNull(list))
  }

  @Test
  fun draggingTowardTheBottomEdgeAutoScrollsFollowsTheFingerAndSavesWithoutSnappingBack() = runComposeUiTest {
    val fixture = showFifteenRows()

    val firstHandle = hasContentDescription(getString(Res.string.reorder_move_row, "Row 0"))
    val startBounds = onAllNodes(firstHandle).onFirst().fetchSemanticsNode().boundsInRoot
    val targetY = with(density) { 330.dp.toPx() }
    val stepY = (targetY - startBounds.center.y) / 10f

    mainClock.autoAdvance = false
    onAllNodes(firstHandle).onFirst().performTouchInput {
      down(center)
      repeat(10) { moveBy(Offset(0f, stepY)) }
    }
    repeat(30) { mainClock.advanceTimeByFrame() }
    val draggedNodes = onAllNodes(hasContentDescription(getString(Res.string.reorder_move_row, "Row 0")))
      .fetchSemanticsNodes()
    val scrolledOrder = fixture.list.lift.shown(fixture.stored.value)
    val indexBeforeDrop = scrolledOrder.indexOf(fixture.ids.first())
    val draggedBounds = onNodeWithText("Row 0").fetchSemanticsNode().boundsInRoot
    val fingerDrift = abs(draggedBounds.center.y - targetY)

    onAllNodes(firstHandle).onFirst().performTouchInput { up() }
    mainClock.autoAdvance = true
    waitForIdle()

    assertTrue(draggedNodes.isNotEmpty(), "lifted row should remain visible while auto-scrolling")
    assertTrue(indexBeforeDrop >= 5, "auto-scroll should carry Row 0 past at least 5 rows, was $indexBeforeDrop")
    assertTrue(
      fingerDrift < with(density) { 48.dp.toPx() },
      "lifted row should stay near the finger while auto-scrolling, drift=$fingerDrift",
    )
    assertEquals(scrolledOrder, fixture.stored.value, "drop should save the order dragged to without snapping back")
  }

  @Test
  fun draggingTowardTheTopEdgeAutoScrollsFollowsTheFingerAndSavesWithoutSnappingBack() = runComposeUiTest {
    val fixture = showFifteenRows()
    runOnIdle { fixture.list.listState.requestScrollToItem(8) }
    waitForIdle()

    val draggedHandle = hasContentDescription(getString(Res.string.reorder_move_row, "Row 11"))
    val startBounds = onAllNodes(draggedHandle).onFirst().fetchSemanticsNode().boundsInRoot
    val targetY = with(density) { 24.dp.toPx() }
    val stepY = (targetY - startBounds.center.y) / 10f

    mainClock.autoAdvance = false
    onAllNodes(draggedHandle).onFirst().performTouchInput {
      down(center)
      repeat(10) { moveBy(Offset(0f, stepY)) }
    }
    repeat(30) { mainClock.advanceTimeByFrame() }
    val scrolledOrder = fixture.list.lift.shown(fixture.stored.value)
    val indexBeforeDrop = scrolledOrder.indexOf(fixture.ids[11])
    val draggedBounds = onNodeWithText("Row 11").fetchSemanticsNode().boundsInRoot
    val fingerDrift = abs(draggedBounds.center.y - targetY)

    onAllNodes(draggedHandle).onFirst().performTouchInput { up() }
    mainClock.autoAdvance = true
    waitForIdle()

    assertTrue(indexBeforeDrop <= 5, "auto-scroll should carry Row 11 up to index <= 5, was $indexBeforeDrop")
    assertTrue(
      fingerDrift < with(density) { 48.dp.toPx() },
      "lifted row should stay near the finger while auto-scrolling, drift=$fingerDrift",
    )
    assertEquals(scrolledOrder, fixture.stored.value, "drop should save the order dragged to without snapping back")
  }

  @Test
  fun draggingTheFirstVisibleRowDownOneSlotDoesNotJumpTheScrollPosition() = runComposeUiTest {
    val fixture = showFifteenRows()

    val firstHandle = hasContentDescription(getString(Res.string.reorder_move_row, "Row 0"))
    val rowPitch = with(density) { 72.dp.toPx() }
    onAllNodes(firstHandle).onFirst().performTouchInput {
      down(center)
      repeat(8) { moveBy(Offset(0f, rowPitch * 0.9f / 8f)) }
      up()
    }
    waitForIdle()

    assertEquals(0, fixture.list.listState.firstVisibleItemIndex)
    assertEquals(fixture.ids[1], fixture.stored.value[0])
    assertEquals(fixture.ids[0], fixture.stored.value[1])
  }

  @Test
  fun swipingARowsBodyInReorderModeScrollsALongListWithoutMovingTheRow() = runComposeUiTest {
    val fixture = showFifteenRows()

    onNodeWithText("Row 3").performTouchInput {
      down(center)
      repeat(10) { moveBy(Offset(0f, -24f)) }
      up()
    }
    waitForIdle()

    assertTrue(
      fixture.list.listState.firstVisibleItemIndex > 0,
      "swiping a row's body should scroll the list, at=${fixture.list.listState.firstVisibleItemIndex}",
    )
    assertEquals(fixture.ids, fixture.stored.value, "scrolling must not reorder the list")
  }

  @Test
  fun longPressingARowsBodyAndDraggingMovesIt() = runComposeUiTest {
    val fixture = showFifteenRows()

    val rowPitch = with(density) { 72.dp.toPx() }
    onNodeWithText("Row 0").performTouchInput {
      down(center)
      advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100L)
      repeat(8) { moveBy(Offset(0f, rowPitch * 1.2f / 8f)) }
      up()
    }
    waitForIdle()

    assertEquals(fixture.ids[1], fixture.stored.value[0])
    assertEquals(fixture.ids[0], fixture.stored.value[1])
  }

  @Test
  fun longPressingARowsBodyAndReleasingWithoutMovingPutsItBackWithoutSavingOrAnnouncing() = runComposeUiTest {
    val fixture = showFifteenRows()

    onNodeWithText("Row 0").performTouchInput {
      down(center)
      advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100L)
      up()
    }
    waitForIdle()

    assertNull(fixture.list.lift.lifted)
    assertEquals(0, fixture.reordering.moves)
    assertNull(fixture.list.outcomes.saved)
    assertEquals(fixture.ids, fixture.stored.value)
  }

  @Test
  fun releasingABodyPressBeforeLongPressTimeoutNeitherLiftsNorScrolls() = runComposeUiTest {
    val fixture = showFifteenRows()

    onNodeWithText("Row 0").performTouchInput {
      down(center)
      moveBy(Offset(0f, -2f))
      advanceEventTime(viewConfiguration.longPressTimeoutMillis / 2)
      up()
    }
    waitForIdle()

    assertNull(fixture.list.lift.lifted)
    assertEquals(0, fixture.list.listState.firstVisibleItemIndex)
    assertEquals(0, fixture.list.listState.firstVisibleItemScrollOffset)
    assertEquals(0, fixture.reordering.moves)
    assertTrue(fixture.haptics.performed.isEmpty())
  }

  @Test
  fun longPressingARowsBodyFiresLongPressHapticAndDraggingTheHandleDoesNot() = runComposeUiTest {
    val fixture = showFifteenRows()
    val firstHandle = hasContentDescription(getString(Res.string.reorder_move_row, "Row 0"))
    val rowPitch = with(density) { 72.dp.toPx() }

    onAllNodes(firstHandle).onFirst().performTouchInput {
      down(center)
      repeat(8) { moveBy(Offset(0f, rowPitch * 0.9f / 8f)) }
      up()
    }
    waitForIdle()
    assertTrue(fixture.haptics.performed.isEmpty(), "handle drag should not fire long-press haptic")

    onNodeWithText("Row 1").performTouchInput {
      down(center)
      advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100L)
      up()
    }
    waitForIdle()
    assertEquals(listOf(HapticFeedbackType.LongPress), fixture.haptics.performed)
  }

  @Test
  fun togglingReorderModeOnCompactKeepsTheListCompositionAliveAndAnimatesHandles() = runComposeUiTest {
    var disposes = 0
    var control: ReorderControl? = null
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        CompositionLocalProvider(LocalShellNavigator provides rememberShellNavigator(Destination.Library)) {
          val list = rememberReorderableList(rememberMoves()) { it }
          val reorder = list.control(KIND, ids.size)
          control = reorder
          val content = TopLevelContent.Items(
            EmptyBlock(Res.drawable.ic_person, "Empty", "None"),
            TitleControls(reorder = reorder),
            scroll = list.listState,
          ) {
            DisposableEffect(Unit) { onDispose { disposes++ } }
            ReorderableColumn(list, ids, identity, PaddingValues()) {
              reorderableRows { row, reorderRow ->
                Row(reorderRow.modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
                  reorderRow.avatar {}()
                  Text(row.toString())
                }
              }
            }
          }
          TopLevelScreen(Destination.Library, content)
        }
      }
    }
    waitForIdle()
    val startLeft = onNodeWithText(ids.first().toString()).fetchSemanticsNode().boundsInRoot.left

    mainClock.autoAdvance = false
    runOnIdle { checkNotNull(control).onStart() }
    mainClock.advanceTimeBy(80L)
    val midLeft = onNodeWithText(ids.first().toString()).fetchSemanticsNode().boundsInRoot.left
    mainClock.autoAdvance = true
    waitForIdle()
    val endLeft = onNodeWithText(ids.first().toString()).fetchSemanticsNode().boundsInRoot.left

    runOnIdle { checkNotNull(control).onDone() }
    waitForIdle()

    assertEquals(0, disposes, "toggling reorder mode must not dispose and recompose content.list")
    assertTrue(
      midLeft > startLeft && midLeft < endLeft,
      "handle should expand with standard ($startLeft < $midLeft < $endLeft)",
    )
  }
}
