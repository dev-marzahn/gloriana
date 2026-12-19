package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionCloseAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionCloseAnchor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SectionClosesTest {
  private class Rows {
    lateinit var list: LazyListState
    lateinit var closes: SectionCloses
    val anchors = mutableMapOf<Int, SectionCloseAnchor>()
    var shown by mutableStateOf(listOf(0, 1, 2))
  }

  private fun ComposeUiTest.rows(): Rows {
    val rows = Rows()
    setContent {
      rows.list = rememberLazyListState(initialFirstVisibleItemIndex = 1, initialFirstVisibleItemScrollOffset = 100)
      rows.closes = rememberSectionCloses(rows.list)
      LazyColumn(Modifier.height(600.dp), state = rows.list, reverseLayout = true) {
        rows.shown.forEach { row ->
          item(key = row) {
            KeepHeaderWhileClosing(rows.closes) {
              rows.anchors[row] = LocalSectionCloseAnchor.current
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
  fun `each shrink a close shows scrolls the list back by the same amount`() = runComposeUiTest {
    val rows = rows()
    val before = rows.list.firstVisibleItemScrollOffset

    runOnIdle {
      val close = rows.anchors.getValue(1).closing(fromPx = 400)
      close.show(350)
      close.show(320)
    }
    waitForIdle()

    assertEquals(before - 80, rows.list.firstVisibleItemScrollOffset)
  }

  @Test
  fun `a close that overshoots and bounces back is given back the bounce`() = runComposeUiTest {
    val rows = rows()
    val before = rows.list.firstVisibleItemScrollOffset

    runOnIdle {
      val close = rows.anchors.getValue(1).closing(fromPx = 400)
      close.show(300)
      close.show(320)
    }
    waitForIdle()

    assertEquals(before - 80, rows.list.firstVisibleItemScrollOffset)
  }

  @Test
  fun `a close is in progress until it ends, and row placement stops animating meanwhile`() = runComposeUiTest {
    val rows = rows()

    val close = runOnIdle { rows.anchors.getValue(1).closing(fromPx = 400) }
    val during = rows.closes.inProgress
    runOnIdle { close.end() }

    assertTrue(during)
    assertFalse(rows.closes.inProgress)
  }

  @Test
  fun `starting a close in another row ends the first, which then moves nothing`() = runComposeUiTest {
    val rows = rows()

    val first = runOnIdle { rows.anchors.getValue(1).closing(fromPx = 400) }
    val second = runOnIdle { rows.anchors.getValue(2).closing(fromPx = 400) }
    val before = rows.list.firstVisibleItemScrollOffset
    runOnIdle { first.show(300) }
    waitForIdle()

    assertTrue(first.ended)
    assertFalse(second.ended)
    assertTrue(rows.closes.inProgress)
    assertEquals(before, rows.list.firstVisibleItemScrollOffset)
  }

  @Test
  fun `a row leaving the list mid-close ends its close`() = runComposeUiTest {
    val rows = rows()

    val close = runOnIdle { rows.anchors.getValue(1).closing(fromPx = 400) }
    rows.shown = listOf(0, 2, 3)
    waitForIdle()

    assertTrue(close.ended)
    assertFalse(rows.closes.inProgress)
  }
}
