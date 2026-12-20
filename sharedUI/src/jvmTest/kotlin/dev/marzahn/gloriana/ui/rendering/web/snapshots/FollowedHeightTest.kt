package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class FollowedHeightTest {
  private class Moves {
    var total = 0
    var started = 0
    var ended = 0
    val anchor = SectionMoveAnchor { fromPx ->
      started++
      SectionMove(fromPx, onHeightChange = { changePx -> total += changePx }, onEnd = { ended++ })
    }
  }

  private class Follow {
    val moves = Moves()
    var content by mutableIntStateOf(300)
    var attached by mutableStateOf(true)
    var shown = 0
    var lowest = Int.MAX_VALUE
  }

  private fun ComposeUiTest.follow(spec: FiniteAnimationSpec<Int>?, anchored: Boolean = true): Follow {
    val follow = Follow()
    val anchor = follow.moves.anchor.takeIf { anchored }
    mainClock.autoAdvance = false
    setContent {
      CompositionLocalProvider(LocalDensity provides Density(1f)) {
        if (follow.attached) {
          Box(
            Modifier
              .onSizeChanged {
                follow.shown = it.height
                follow.lowest = minOf(follow.lowest, it.height)
              }
              .followHeight(spec, anchor),
          ) {
            Box(Modifier.width(100.dp).height(follow.content.dp))
          }
        }
      }
    }
    mainClock.advanceTimeByFrame()
    return follow
  }

  @Test
  fun `a closing frame eases down while the list is told each step it shrank`() = runComposeUiTest {
    val follow = follow(tween(durationMillis = 160, easing = LinearEasing))

    follow.content = 100
    mainClock.advanceTimeBy(80)
    val midway = follow.shown
    val reportedMidway = follow.moves.total
    val endedMidway = follow.moves.ended
    mainClock.advanceTimeBy(400)

    assertTrue(midway in 101..299, "midway $midway")
    assertEquals(midway - 300, reportedMidway)
    assertEquals(0, endedMidway)
    assertEquals(100, follow.shown)
    assertEquals(-200, follow.moves.total)
    assertEquals(1, follow.moves.ended)
  }

  @Test
  fun `under reduced motion the frame lands at once and reports the whole change`() = runComposeUiTest {
    val follow = follow(spec = null)

    follow.content = 100
    mainClock.advanceTimeByFrame()
    mainClock.advanceTimeByFrame()

    assertEquals(100, follow.shown)
    assertEquals(-200, follow.moves.total)
    assertEquals(1, follow.moves.ended)
  }

  @Test
  fun `a frame no tap moves takes its content's height in the frame the content changes`() = runComposeUiTest {
    val follow = follow(spec = null, anchored = false)

    follow.content = 100
    mainClock.advanceTimeByFrame()
    val shrunk = follow.shown
    follow.content = 300
    mainClock.advanceTimeByFrame()

    assertEquals(100, shrunk)
    assertEquals(300, follow.shown)
    assertEquals(0, follow.moves.started)
  }

  @Test
  fun `an opening frame grows while the list is told each step it grew`() = runComposeUiTest {
    val follow = follow(tween(durationMillis = 160, easing = LinearEasing))

    follow.content = 500
    mainClock.advanceTimeBy(400)

    assertEquals(500, follow.shown)
    assertEquals(1, follow.moves.started)
    assertEquals(200, follow.moves.total)
    assertEquals(1, follow.moves.ended)
  }

  @Test
  fun `reopening mid-close ends the close and the reopening gives back what the close showed`() = runComposeUiTest {
    val follow = follow(tween(durationMillis = 160, easing = LinearEasing))

    follow.content = 100
    mainClock.advanceTimeBy(80)
    follow.content = 300
    mainClock.advanceTimeBy(400)

    assertTrue(follow.lowest in 101..299, "lowest ${follow.lowest}")
    assertEquals(2, follow.moves.started)
    assertEquals(2, follow.moves.ended)
    assertEquals(0, follow.moves.total)
    assertEquals(300, follow.shown)
  }

  @Test
  fun `a frame removed mid-close ends the close`() = runComposeUiTest {
    val follow = follow(tween(durationMillis = 160, easing = LinearEasing))

    follow.content = 100
    mainClock.advanceTimeBy(80)
    follow.attached = false
    mainClock.advanceTimeByFrame()

    assertEquals(1, follow.moves.ended)
  }
}
