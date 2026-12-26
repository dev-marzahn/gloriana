package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.KeepHeaderWhileSectionsMove
import dev.marzahn.gloriana.ui.chats.OneScreenEitherWay
import dev.marzahn.gloriana.ui.chats.SectionMoves
import dev.marzahn.gloriana.ui.chats.rememberSectionMoves
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalTestApi::class, ExperimentalFoundationApi::class)
@HeavyUi
class DesktopSectionTapMovesTest {
  private class VirtualTime {
    private val now = MutableStateFlow(Duration.ZERO)
    private var lastWaitEnds = Duration.ZERO

    suspend fun wait(duration: Duration) {
      val until = lastWaitEnds + duration
      lastWaitEnds = until
      now.first { it >= until }
    }

    fun advanceTo(time: Duration) {
      now.value = time
    }
  }

  private class Row {
    lateinit var moves: SectionMoves
    lateinit var onTap: (SectionTap) -> Unit
    val time = VirtualTime()
  }

  private fun ComposeUiTest.row(deadline: Duration): Row {
    val deadlines = MoveDeadlines(still = deadline, moving = 1.minutes)
    val row = Row()
    setContent {
      val list = rememberLazyListState()
      row.moves = rememberSectionMoves(list)
      val scope = rememberCoroutineScope()
      LazyColumn(
        Modifier.height(600.dp),
        state = list,
        reverseLayout = true,
        cacheWindow = OneScreenEitherWay,
      ) {
        item(key = 0) {
          KeepHeaderWhileSectionsMove(row.moves, rowKey = 0) {
            val moving = SectionMoving(LocalSectionMoveAnchor.current)
            row.onTap = moving.onTap(scope, deadlines, row.time::wait) { 400 }
            Box(Modifier.fillMaxWidth().height(400.dp))
          }
        }
      }
    }
    waitForIdle()
    return row
  }

  private fun tapOn(sample: String?) = SectionTap(CompletableDeferred(sample), density = 1f)

  @Test
  fun `an opening tap that changes no height ends its move by its deadline`() = runComposeUiTest {
    val deadline = 200.milliseconds
    val row = row(deadline)

    runOnIdle { row.onTap(tapOn("0|0|notes")) }
    row.time.advanceTo(deadline - 1.milliseconds)
    val beforeTheDeadline = runOnIdle { row.moves.inProgress }
    row.time.advanceTo(deadline)
    val atTheDeadline = runOnIdle { row.moves.inProgress }

    assertTrue(beforeTheDeadline)
    assertFalse(atTheDeadline)
  }

  @Test
  fun `a tap found beside every section ends only its own move`() = runComposeUiTest {
    mainClock.autoAdvance = false
    val row = row(deadline = 1.minutes)
    val firstSample = CompletableDeferred<String?>()

    runOnIdle {
      row.onTap(SectionTap(firstSample, density = 1f))
      row.onTap(tapOn("1|120|notes"))
      firstSample.complete("")
    }
    mainClock.advanceTimeByFrame()

    assertTrue(row.moves.inProgress)
  }
}
