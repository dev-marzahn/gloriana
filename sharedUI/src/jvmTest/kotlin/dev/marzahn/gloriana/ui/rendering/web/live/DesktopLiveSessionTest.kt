package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset
import dev.marzahn.gloriana.ui.rendering.web.DesktopViewport
import dev.marzahn.gloriana.ui.rendering.web.RawPaintFrame
import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.rendering.web.fakeDesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.awt.event.MouseEvent
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class DesktopLiveSessionTest {
  private fun tapOn(sample: String?) = SectionTap(CompletableDeferred(sample), density = 1f)

  private suspend fun DesktopLiveSession.drawStill(pageShowsTheToggle: Boolean) {
    val showing = lastTapShowing { pageShowsTheToggle.toString() }
    drawn(shown = null, page = PageFollow.Still, lastTapShown = showing != TapShowing.NotYet)
  }

  @Test
  fun `a still frame drawn before the page shows a tapped section toggled leaves the move unsettled`() = runTest {
    val session = DesktopLiveSession()
    session.tapped(tapOn("1|64|notes"))

    session.drawStill(pageShowsTheToggle = false)
    assertFalse(session.settled)

    session.drawStill(pageShowsTheToggle = true)
    assertTrue(session.settled)
  }

  @Test
  fun `a tap that toggles no section settles on the next still frame`() = runTest {
    val session = DesktopLiveSession()
    session.tapped(tapOn(""))

    session.drawStill(pageShowsTheToggle = false)
    assertTrue(session.settled)
  }

  @Test
  fun `a page that never shows the toggle stops holding the move after a while`() = runTest {
    val clock = TestTimeSource()
    val session = DesktopLiveSession(clock)
    session.tapped(tapOn("0|0|notes"))
    session.drawStill(pageShowsTheToggle = false)
    assertFalse(session.settled)

    clock += 5.seconds
    session.drawStill(pageShowsTheToggle = false)
    assertTrue(session.settled)
  }

  @Test
  fun `coordinated paint stages a delayed resized frame and keeps the old bitmap until commit`() {
    val session = DesktopLiveSession()
    val oldFrame = ImageBitmap(100, 300)
    val resizedFrame = ImageBitmap(100, 120)
    session.loaded(oldFrame)

    val stage = session.beginCoordinatedPaint()
    val beforeApplied = session.appliedStage()
    session.drawn(shown = ImageBitmap(100, 300), page = PageFollow.Still, lastTapShown = true, forStage = beforeApplied)
    assertFalse(stage.ready.isCompleted)
    assertSame(oldFrame, session.frame)

    stage.markApplied()
    session.drawn(shown = ImageBitmap(100, 300), page = PageFollow.Still, lastTapShown = true, forStage = beforeApplied)
    assertFalse(stage.ready.isCompleted)
    session.drawn(shown = null, page = PageFollow.Resized, lastTapShown = true, forStage = session.appliedStage())
    assertFalse(stage.ready.isCompleted)
    assertSame(oldFrame, session.frame)

    session.drawn(shown = resizedFrame, page = PageFollow.Still, lastTapShown = true, forStage = session.appliedStage())
    assertTrue(stage.ready.isCompleted)
    assertSame(oldFrame, session.frame)

    session.commitCoordinatedPaint(stage, resizedFrame)
    assertSame(resizedFrame, session.frame)
    assertTrue(session.settled)
  }

  @Test
  fun `coordinated apply arms the stage before requesting repaint so an immediate paint is not lost`() = runTest {
    val session = DesktopLiveSession()
    val oldFrame = ImageBitmap(100, 300)
    val newFrame = ImageBitmap(100, 120)
    session.loaded(oldFrame)
    session.onCoordinatedRepaint = {
      session.drawn(shown = newFrame, page = PageFollow.Still, lastTapShown = true, forStage = session.appliedStage())
    }

    applyCoordinatedDesktop(live = null, session = session, apply = {}, paintTimeout = 50.milliseconds)

    assertSame(newFrame, session.frame)
    assertTrue(session.settled)
  }

  @Test
  fun `a waiting snapshot changes only with the live page's resized frame`() = runTest {
    val session = DesktopLiveSession()
    val openFrame = ImageBitmap(100, 300)
    val closedFrame = ImageBitmap(100, 120)
    session.loaded(openFrame)
    val reveal = SectionReveal(scope = backgroundScope)
    val generation = assertNotNull(reveal.begin())
    val live = generation.claimLive()
    val snapshot = generation.joinSnapshot()
    val liveFramesAtSnapshotChange = mutableListOf<ImageBitmap?>()
    launch { snapshot.awaitReveal { liveFramesAtSnapshotChange += session.frame } }
    reveal.seal(generation)

    launch { applyCoordinatedDesktop(live, session, apply = {}) }
    testScheduler.runCurrent()
    session.drawn(shown = null, page = PageFollow.Resized, lastTapShown = true, forStage = session.appliedStage())
    testScheduler.runCurrent()
    assertEquals(emptyList(), liveFramesAtSnapshotChange)
    assertSame(openFrame, session.frame)

    session.drawn(shown = closedFrame, page = PageFollow.Still, lastTapShown = true, forStage = session.appliedStage())
    testScheduler.runCurrent()
    assertSame(closedFrame, liveFramesAtSnapshotChange.single())
  }

  @Test
  fun `coordinated paint timeout leaves the old frame unsettled so the follower can still recover`() = runTest {
    val session = DesktopLiveSession()
    val oldFrame = ImageBitmap(100, 300)
    session.loaded(oldFrame)

    applyCoordinatedDesktop(live = null, session = session, apply = {}, paintTimeout = 10.milliseconds)

    assertSame(oldFrame, session.frame)
    assertFalse(session.settled)
  }

  @Test
  fun `flushing an undecided coordinated release cancels native press instead of clicking the page`() =
    runTest {
      val sample = CompletableDeferred<String?>()
      var nativeCommitted = false
      var coordinatedCommitted = false
      val tap = SectionTap(
        hit = sample,
        density = 1f,
      ) { _, native, _ ->
        if (native) nativeCommitted = true else coordinatedCommitted = true
      }
      val events = mutableListOf<MouseEvent>()
      var onTapCalls = 0
      val coordinator = DesktopReleaseCoordinator(
        sendMouseEvent = { events += it },
        onTap = { onTapCalls++ },
        coordinated = true,
        scope = this,
      )

      coordinator.handle(tap, wasDown = true, at = IntOffset(40, 12), uptime = 100L)
      coordinator.flush()

      assertTrue(events.isEmpty())
      assertFalse(nativeCommitted)
      assertFalse(coordinatedCommitted)

      sample.complete("1|120|status")
      testScheduler.advanceUntilIdle()

      assertFalse(nativeCommitted)
      assertTrue(coordinatedCommitted)
      assertEquals(1, onTapCalls)
      assertTrue(events.none { it.id == MouseEvent.MOUSE_RELEASED && it.x == 40 && it.y == 12 })
      assertTrue(events.any { it.id == MouseEvent.MOUSE_RELEASED && it.x == -1 && it.y == -1 })
    }

  @Test
  fun `flushing an undecided coordinated release that resolves to a miss releases to the page`() =
    runTest {
      val sample = CompletableDeferred<String?>()
      var nativeCommitted = false
      var coordinatedCommitted = false
      val tap = SectionTap(
        hit = sample,
        density = 1f,
      ) { _, native, _ ->
        if (native) nativeCommitted = true else coordinatedCommitted = true
      }
      val events = mutableListOf<MouseEvent>()
      var onTapCalls = 0
      val coordinator = DesktopReleaseCoordinator(
        sendMouseEvent = { events += it },
        onTap = { onTapCalls++ },
        coordinated = true,
        scope = this,
      )

      coordinator.handle(tap, wasDown = true, at = IntOffset(40, 12), uptime = 100L)
      coordinator.flush()

      assertTrue(events.isEmpty())
      assertFalse(nativeCommitted)
      assertFalse(coordinatedCommitted)

      sample.complete("")
      testScheduler.advanceUntilIdle()

      assertTrue(nativeCommitted)
      assertFalse(coordinatedCommitted)
      assertEquals(1, onTapCalls)
      assertTrue(events.any { it.id == MouseEvent.MOUSE_RELEASED && it.x == 40 && it.y == 12 })
      assertTrue(events.none { it.id == MouseEvent.MOUSE_RELEASED && it.x == -1 && it.y == -1 })
    }

  @Test
  fun `a second release handled after flushing an undecided release settles independently without being clobbered`() =
    runTest {
      val firstSample = CompletableDeferred<String?>()
      val secondSample = CompletableDeferred<String?>()
      var firstCoordinated = false
      var secondNative = false
      val firstTap = SectionTap(hit = firstSample, density = 1f) { _, native, _ ->
        if (!native) firstCoordinated = true
      }
      val secondTap = SectionTap(hit = secondSample, density = 1f) { _, native, _ ->
        if (native) secondNative = true
      }
      val events = mutableListOf<MouseEvent>()
      var onTapCalls = 0
      val coordinator = DesktopReleaseCoordinator(
        sendMouseEvent = { events += it },
        onTap = { onTapCalls++ },
        coordinated = true,
        scope = this,
      )

      coordinator.handle(firstTap, wasDown = true, at = IntOffset(40, 12), uptime = 100L)
      coordinator.flush()
      coordinator.handle(secondTap, wasDown = true, at = IntOffset(80, 24), uptime = 200L)

      firstSample.complete("1|120|status")
      testScheduler.advanceUntilIdle()

      assertTrue(firstCoordinated)
      assertFalse(secondNative)
      assertEquals(1, onTapCalls)
      assertTrue(events.any { it.id == MouseEvent.MOUSE_RELEASED && it.x == -1 && it.y == -1 })
      assertTrue(events.none { it.id == MouseEvent.MOUSE_RELEASED && it.x == 80 && it.y == 24 })

      secondSample.complete("")
      coordinator.flush()

      assertTrue(secondNative)
      assertEquals(2, onTapCalls)
      assertTrue(events.any { it.id == MouseEvent.MOUSE_RELEASED && it.x == 80 && it.y == 24 })
    }

  @Test
  fun `coordinated tap starts a SectionMove so the list receives the shrink report`() = runTest {
    val tap = tapOn("1|120|status")
    val moving = SectionMoving()
    val reported = mutableListOf<Int>()
    moving.anchor = object : SectionMoveAnchor {
      override val reveal: SectionReveal = SectionReveal.Immediate
      override fun moving(fromPx: Int): SectionMove = SectionMove(fromPx, onHeightChange = { reported += it })
    }
    val coordinator = DesktopReleaseCoordinator(
      sendMouseEvent = {},
      onTap = moving.onTap(this, MoveDeadlines(1.seconds, 2.seconds), shownHeightPx = { 300 }),
      coordinated = true,
      scope = this,
    )

    coordinator.handle(tap, wasDown = true, at = IntOffset(40, 12), uptime = 100L)
    moving.show(120)

    assertEquals(listOf(-180), reported)
  }

  @Test
  fun `frame follower serializes coordinated repaint with frame handling and rejects obsolete pre-resize frames`() =
    runTest {
      val env = SnapshotEnvironment(
        theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF000000.toInt()),
        fontSizeCssPx = 16f,
        density = 1f,
        widthPx = 100,
        loadImages = false,
      )
      val viewport = LiveViewportSize(env, initialHeightPx = 300, toggles = null)
      val session = DesktopLiveSession()
      val frames = Channel<ReceivedFrame>(Channel.CONFLATED)
      val repaintRequests = Channel<Unit>(Channel.CONFLATED)
      var activeMeasures = 0
      var maxConcurrentMeasures = 0
      val configuredHeights = mutableListOf<Int>()
      val surface = object : LiveViewportSurface {
        override suspend fun read(script: String): String {
          activeMeasures++
          maxConcurrentMeasures = maxOf(maxConcurrentMeasures, activeMeasures)
          return try {
            "120"
          } finally {
            activeMeasures--
          }
        }

        override fun configureViewport(viewport: DesktopViewport) {
          configuredHeights += viewport.logicalHeight
        }

        override fun invalidate() = Unit
      }
      val follower = LiveFrameFollower(viewport, session, surface)
      val job = launch { follower.follow(frames, repaintRequests) }
      try {
        val stage = session.beginCoordinatedPaint()
        val preApplyFrame = ReceivedFrame(RawPaintFrame(ByteArray(100 * 300 * 4), 100, 300), session.appliedStage())
        stage.markApplied()

        frames.trySend(preApplyFrame)
        repaintRequests.trySend(Unit)
        testScheduler.runCurrent()

        assertFalse(stage.ready.isCompleted)
        assertEquals(listOf(120), configuredHeights)

        frames.trySend(ReceivedFrame(RawPaintFrame(ByteArray(100 * 300 * 4), 100, 300), session.appliedStage()))
        testScheduler.runCurrent()
        assertFalse(stage.ready.isCompleted)

        frames.trySend(ReceivedFrame(RawPaintFrame(ByteArray(100 * 120 * 4), 100, 120), session.appliedStage()))
        testScheduler.runCurrent()

        val committed = assertNotNull(stage.ready.await())
        assertEquals(120, committed.height)
        assertEquals(1, maxConcurrentMeasures)
      } finally {
        job.cancel()
        frames.close()
        repaintRequests.close()
      }
    }

  @Test
  fun `frame follower settles after a read of the page gives up`() = runTest {
    val env = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF000000.toInt()),
      fontSizeCssPx = 16f,
      density = 1f,
      widthPx = 100,
      loadImages = false,
    )
    val viewport = LiveViewportSize(env, initialHeightPx = 120, toggles = null)
    val session = DesktopLiveSession()
    val frames = Channel<ReceivedFrame>(Channel.CONFLATED)
    val repaintRequests = Channel<Unit>(Channel.CONFLATED)
    var showTapProbes = 0
    val renderer = fakeDesktopWebRenderer(livePageAnswerLimit = 20.milliseconds) { method, params ->
      assertEquals("Runtime.evaluate", method)
      val script = Json.parseToJsonElement(requireNotNull(params)).jsonObject["expression"]?.jsonPrimitive?.content
      when (script) {
        SectionTapScripts.showsTapped(open = true) -> {
          showTapProbes++
          if (showTapProbes == 1) {
            CompletableFuture()
          } else {
            CompletableFuture.completedFuture("""{"result":{"value":"true"}}""")
          }
        }
        PageExtent.READ -> CompletableFuture.completedFuture("""{"result":{"value":"120"}}""")
        else -> CompletableFuture.completedFuture("""{"result":{"value":""}}""")
      }
    }

    val follower = LiveFrameFollower(viewport, session, renderer)
    val job = launch { follower.follow(frames, repaintRequests) }
    try {
      session.tapped(tapOn("0|0|notes"))
      frames.trySend(ReceivedFrame(RawPaintFrame(ByteArray(100 * 120 * 4), 100, 120), null))
      testScheduler.advanceTimeBy(30.milliseconds)
      testScheduler.runCurrent()

      assertTrue(job.isActive)
      assertFalse(session.settled)

      frames.trySend(ReceivedFrame(RawPaintFrame(ByteArray(100 * 120 * 4), 100, 120), null))
      testScheduler.runCurrent()
      assertTrue(session.settled)
      assertEquals(2, showTapProbes)
    } finally {
      job.cancel()
      frames.close()
      repaintRequests.close()
      renderer.destroy()
    }
  }
}
