package dev.marzahn.gloriana.ui.rendering.web.live

import dev.marzahn.gloriana.ui.rendering.web.DesktopViewport
import dev.marzahn.gloriana.ui.rendering.web.RawPaintFrame
import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val WIDTH_PX = 100
private const val CLOSED_PX = 64
private const val OPEN_PX = 956
private const val OPENING_TAP = "0|0|notes"
private const val CLOSING_TAP = "1|$CLOSED_PX|notes"
private val ANSWER_LOST_AFTER = 5.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopLiveMoveTest {
  private sealed interface Answer {
    data class Given(val value: String) : Answer

    data object Lost : Answer

    data object ScriptFailed : Answer
  }

  private class ScriptedPage(
    startHeightPx: Int,
    heights: List<Answer>,
    showsTheTap: List<Answer>,
  ) : LiveViewportSurface {
    val frames = Channel<ReceivedFrame>(Channel.CONFLATED)
    var repaints = 0
      private set
    private var viewportPx = startHeightPx
    private val heights = Answers(heights)
    private val showsTheTap = Answers(showsTheTap)

    override suspend fun evaluate(script: String): String? =
      if (script == PageExtent.READ) heights.next() else showsTheTap.next()

    override fun configureViewport(viewport: DesktopViewport) {
      viewportPx = viewport.logicalHeight
    }

    override fun invalidate() {
      repaints++
      frames.trySend(ReceivedFrame(RawPaintFrame(ByteArray(WIDTH_PX * viewportPx * 4), WIDTH_PX, viewportPx), null))
    }
  }

  private class Answers(private val inOrder: List<Answer>) {
    private var asked = 0

    suspend fun next(): String? = when (val answer = inOrder[minOf(asked++, inOrder.lastIndex)]) {
      is Answer.Given -> answer.value
      Answer.Lost -> {
        delay(ANSWER_LOST_AFTER)
        null
      }
      Answer.ScriptFailed -> null
    }
  }

  private class FollowedTap(val move: SectionMove, val changesPx: List<Int>, val session: DesktopLiveSession)

  private fun heights(vararg px: Int) = px.map { Answer.Given(it.toString()) }

  private fun TestScope.tap(sample: String, startHeightPx: Int, page: ScriptedPage): FollowedTap {
    val environment = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF000000.toInt()),
      fontSizeCssPx = 16f,
      density = 1f,
      widthPx = WIDTH_PX,
      loadImages = false,
    )
    val changesPx = mutableListOf<Int>()
    lateinit var move: SectionMove
    val moving = SectionMoving(
      SectionMoveAnchor { fromPx -> SectionMove(fromPx, onHeightChange = { changesPx += it }).also { move = it } },
    )
    lateinit var session: DesktopLiveSession
    session = DesktopLiveSession(
      clock = testTimeSource,
      onFramePainted = { moving.showDrawn(requireNotNull(session.frame).height, session.settled) },
    )
    val viewport = LiveViewportSize(environment, startHeightPx, toggles = null)
    backgroundScope.launch { LiveFrameFollower(viewport, session, page).follow(page.frames, Channel()) }
    val deadlines = (null as SectionToggles?).moveDeadlines
    val onTap = moving.onTap(backgroundScope, deadlines, wait = { delay(it) }, session::tapped) { startHeightPx }

    onTap(SectionTap(CompletableDeferred(sample), density = 1f))
    page.invalidate()
    return FollowedTap(move, changesPx, session)
  }

  @Test
  fun `an opening whose page loses its first answer still tells the list how much it grew`() = runTest {
    val page = ScriptedPage(
      startHeightPx = CLOSED_PX,
      heights = heights(OPEN_PX),
      showsTheTap = listOf(Answer.Lost, Answer.Given("true")),
    )
    val opening = tap(OPENING_TAP, CLOSED_PX, page)

    advanceTimeBy(ANSWER_LOST_AFTER * 2)

    assertEquals(OPEN_PX, opening.session.frame?.height)
    assertEquals(OPEN_PX - CLOSED_PX, opening.changesPx.sum())
    assertTrue(opening.move.ended)
  }

  @Test
  fun `a closing whose page loses its last height still shrinks and tells the list`() = runTest {
    val page = ScriptedPage(
      startHeightPx = OPEN_PX,
      heights = listOf(Answer.Lost) + heights(CLOSED_PX),
      showsTheTap = listOf(Answer.Given("true")),
    )
    val closing = tap(CLOSING_TAP, OPEN_PX, page)

    advanceTimeBy(ANSWER_LOST_AFTER * 2)

    assertEquals(CLOSED_PX, closing.session.frame?.height)
    assertEquals(CLOSED_PX - OPEN_PX, closing.changesPx.sum())
    assertTrue(closing.move.ended)
  }

  @Test
  fun `a closing still shrinks to its last height after a slow page used up its resizes on the way`() = runTest {
    val page = ScriptedPage(
      startHeightPx = OPEN_PX,
      heights = heights(800, 600, 400, 200, CLOSED_PX),
      showsTheTap = List(4) { Answer.Given("false") } + Answer.Given("true"),
    )
    val closing = tap(CLOSING_TAP, OPEN_PX, page)

    advanceTimeBy(ANSWER_LOST_AFTER)

    assertEquals(CLOSED_PX, closing.session.frame?.height)
    assertEquals(CLOSED_PX - OPEN_PX, closing.changesPx.sum())
    assertTrue(closing.move.ended)
  }

  @Test
  fun `a tap that changes no height holds its move until the page answered and a deadline passed`() = runTest {
    val page = ScriptedPage(
      startHeightPx = CLOSED_PX,
      heights = heights(CLOSED_PX),
      showsTheTap = listOf(Answer.Lost, Answer.Given("true")),
    )
    val opening = tap(OPENING_TAP, CLOSED_PX, page)

    advanceTimeBy(ANSWER_LOST_AFTER)
    assertFalse(opening.move.ended)

    advanceTimeBy(ANSWER_LOST_AFTER)
    assertTrue(opening.move.ended)
    assertEquals(emptyList(), opening.changesPx)
  }

  @Test
  fun `a page that stops answering does not hold its move open`() = runTest {
    val page = ScriptedPage(
      startHeightPx = CLOSED_PX,
      heights = listOf(Answer.Lost),
      showsTheTap = listOf(Answer.Lost),
    )
    val opening = tap(OPENING_TAP, CLOSED_PX, page)

    advanceTimeBy(ANSWER_LOST_AFTER * 3)

    assertTrue(opening.move.ended)
    assertEquals(emptyList(), opening.changesPx)
  }

  @Test
  fun `a page whose height can never be read settles and is painted no more`() = runTest {
    val page = ScriptedPage(
      startHeightPx = CLOSED_PX,
      heights = listOf(Answer.ScriptFailed),
      showsTheTap = listOf(Answer.Given("true")),
    )
    val opening = tap(OPENING_TAP, CLOSED_PX, page)

    advanceTimeBy(ANSWER_LOST_AFTER)
    assertTrue(opening.session.settled)
    assertTrue(opening.move.ended)

    val repaintsOnceSettled = page.repaints
    advanceTimeBy(ANSWER_LOST_AFTER)
    assertEquals(repaintsOnceSettled, page.repaints)
  }
}
