package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SectionMovesTest {
  private class Rows {
    lateinit var list: LazyListState
    lateinit var moves: SectionMoves
    val anchors = mutableMapOf<Int, SectionMoveAnchor>()
    var shown by mutableStateOf(listOf(0, 1, 2))
  }

  private fun ComposeUiTest.rows(): Rows {
    val rows = Rows()
    setContent {
      rows.list = rememberLazyListState(initialFirstVisibleItemIndex = 1, initialFirstVisibleItemScrollOffset = 100)
      rows.moves = rememberSectionMoves(rows.list)
      LazyColumn(Modifier.height(600.dp), state = rows.list, reverseLayout = true) {
        rows.shown.forEach { row ->
          item(key = row) {
            KeepHeaderWhileSectionsMove(rows.moves, rowKey = row) {
              rows.anchors[row] = LocalSectionMoveAnchor.current
              Box(Modifier.fillMaxWidth().height(400.dp))
            }
          }
        }
      }
    }
    waitForIdle()
    return rows
  }

  @Test
  fun `each shrink a move shows scrolls the list back by the same amount`() = runComposeUiTest {
    val rows = rows()
    val before = rows.list.firstVisibleItemScrollOffset

    runOnIdle {
      val move = rows.anchors.getValue(1).moving(fromPx = 400)
      move.show(350)
      move.show(320)
    }
    waitForIdle()

    assertEquals(before - 80, rows.list.firstVisibleItemScrollOffset)
  }

  @Test
  fun `each growth a move shows scrolls the list on by the same amount`() = runComposeUiTest {
    val rows = rows()
    val before = rows.list.firstVisibleItemScrollOffset

    runOnIdle {
      val move = rows.anchors.getValue(1).moving(fromPx = 400)
      move.show(430)
      move.show(470)
    }
    waitForIdle()

    assertEquals(before + 70, rows.list.firstVisibleItemScrollOffset)
  }

  @Test
  fun `a close that overshoots and bounces back is given back the bounce`() = runComposeUiTest {
    val rows = rows()
    val before = rows.list.firstVisibleItemScrollOffset

    runOnIdle {
      val move = rows.anchors.getValue(1).moving(fromPx = 400)
      move.show(300)
      move.show(320)
    }
    waitForIdle()

    assertEquals(before - 80, rows.list.firstVisibleItemScrollOffset)
  }

  @Test
  fun `the header is held against the list moving under it during a move`() = runComposeUiTest {
    val rows = rows()
    val before = rows.list.firstVisibleItemScrollOffset

    runOnIdle {
      val move = rows.anchors.getValue(1).moving(fromPx = 400)
      move.show(350)
      rows.list.dispatchRawDelta(-30f)
      move.show(320)
    }
    waitForIdle()

    assertEquals(before - 80, rows.list.firstVisibleItemScrollOffset)
  }

  @Test
  fun `a move is in progress until the frame after it ends`() = runComposeUiTest {
    val rows = rows()

    val move = runOnIdle { rows.anchors.getValue(1).moving(fromPx = 400) }
    val during = rows.moves.inProgress
    val atItsEnd = runOnIdle {
      move.end()
      rows.moves.inProgress
    }
    waitForIdle()

    assertTrue(during)
    assertTrue(atItsEnd)
    assertFalse(rows.moves.inProgress)
  }

  @Test
  fun `starting a move in another row ends the first, which then moves nothing`() = runComposeUiTest {
    val rows = rows()

    val first = runOnIdle { rows.anchors.getValue(1).moving(fromPx = 400) }
    val second = runOnIdle { rows.anchors.getValue(2).moving(fromPx = 400) }
    val before = rows.list.firstVisibleItemScrollOffset
    runOnIdle { first.show(300) }
    waitForIdle()

    assertTrue(first.ended)
    assertFalse(second.ended)
    assertTrue(rows.moves.inProgress)
    assertEquals(before, rows.list.firstVisibleItemScrollOffset)
  }

  @Test
  fun `a row leaving the list mid-move ends its move`() = runComposeUiTest {
    val rows = rows()

    val move = runOnIdle { rows.anchors.getValue(1).moving(fromPx = 400) }
    rows.shown = listOf(0, 2, 3)
    waitForIdle()

    assertTrue(move.ended)
    assertFalse(rows.moves.inProgress)
  }
}
