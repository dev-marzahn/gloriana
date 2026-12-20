package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.ChatDisplayState
import dev.marzahn.gloriana.ui.chats.ShownBlockStates
import dev.marzahn.gloriana.ui.chats.rememberShownBlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.DETAIL_KEY
import dev.marzahn.gloriana.ui.rendering.blocks.indexWebDetails
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.LiveReveal
import dev.marzahn.gloriana.ui.rendering.web.RevealTicket
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class SectionTapsTest {
  @Test
  fun `a pending page update cannot delay sampling until after native activation`() = runTest {
    val update = CompletableDeferred<String?>()
    var displayed = "0|0|status"
    val saved = CompletableDeferred<Pair<String, Boolean>>()
    var first = true
    val taps = SectionTaps(
      this, 1f, 8f, 500L,
      evaluate = {
        if (first) {
          first = false
          update.await()
        } else {
          displayed
        }
      },
      repeatChoice = { id, open ->
        saved.complete(id to !open)
        false
      },
      toggles = SectionToggles.of(motion = null),
      targeting = TapTargeting.UnderThePointer,
    )
    launch(start = CoroutineStart.UNDISPATCHED) { taps.applyChoices(mapOf("notebook" to false)) }
    taps.start(Offset.Zero, 0L)
    taps.finish(Offset.Zero, 30L)?.commitNative()
    displayed = "1|0|status"
    update.complete(null)
    assertEquals("status" to true, saved.await())
  }

  @Test
  fun `releasing an open section after its sample returned hands back the closed page's height in device pixels`() =
    runTest {
      val taps = tapsSampling(this) { "1|120.5|notebook" }

      taps.start(Offset.Zero, 0L)

      assertEquals(241, taps.finish(Offset.Zero, 100L)?.closedPagePx())
    }

  @Test
  fun `releasing a closed section is a tap that closes nothing`() = runTest {
    val opening = tapsSampling(this) { "0|0|notebook" }

    opening.start(Offset.Zero, 0L)

    assertNull(assertNotNull(opening.finish(Offset.Zero, 100L)).closedPagePx())
  }

  @Test
  fun `a tap released before its sample returns learns its section once the sample answers`() = runTest {
    val unanswered = CompletableDeferred<String?>()
    val pending = tapsSampling(this) { unanswered.await() }
    pending.start(Offset.Zero, 0L)
    val tap = assertNotNull(pending.finish(Offset.Zero, 100L))
    var heard = false
    tap.whenDecided { heard = true }

    val undecided = !tap.decided && tap.closedPagePx() == null
    unanswered.complete("1|50|notebook")
    testScheduler.advanceUntilIdle()

    assertTrue(undecided)
    assertTrue(heard)
    assertEquals(100, tap.closedPagePx())
  }

  @Test
  fun `a scroll, a long press or a press beside every summary is no tap`() = runTest {
    val scrolled = tapsSampling(this) { "1|120|notebook" }
    val held = tapsSampling(this) { "1|120|notebook" }
    val beside = tapsSampling(this) { "" }

    scrolled.start(Offset.Zero, 0L)
    scrolled.move(Offset(0f, 40f))
    held.start(Offset.Zero, 0L)
    beside.start(Offset.Zero, 0L)

    assertNull(scrolled.finish(Offset(0f, 40f), 100L))
    assertNull(held.finish(Offset.Zero, 600L))
    assertNull(beside.finish(Offset.Zero, 100L)?.section)
  }

  @Test
  fun `a press beside every summary that the page still toggles is remembered once the release is drawn`() =
    runTest {
      val drawn = CompletableDeferred<Unit>()
      val answers = ArrayDeque(listOf("", "0|0|status"))
      val remembered = mutableListOf<Pair<String, Boolean>>()
      val taps = SectionTaps(
        this, 2f, 8f, 500L,
        evaluate = { answers.removeFirstOrNull() },
        repeatChoice = { id, open ->
          remembered += id to !open
          false
        },
        toggles = SectionToggles.of(motion = null),
        targeting = TapTargeting.RetargetedByThePage { drawn.await() },
      )

      taps.start(Offset.Zero, 0L)
      taps.finish(Offset.Zero, 100L)?.commitNative()
      testScheduler.advanceUntilIdle()
      val beforeDrawn = remembered.toList()
      drawn.complete(Unit)
      testScheduler.advanceUntilIdle()

      assertEquals(emptyList(), beforeDrawn)
      assertEquals(listOf("status" to true), remembered)
    }

  @Test
  fun `a key that activates the focused summary is let through only once its section has been read`() = runTest {
    val answer = CompletableDeferred<String?>()
    val remembered = mutableListOf<Pair<String, Boolean>>()
    val taps = SectionTaps(
      this, 2f, 8f, 500L,
      evaluate = { answer.await() },
      repeatChoice = { id, open ->
        remembered += id to !open
        false
      },
      toggles = SectionToggles.of(motion = null),
      targeting = TapTargeting.UnderThePointer,
    )
    var keyDelivered = false

    taps.activateFocused { keyDelivered = true }
    testScheduler.advanceUntilIdle()
    val deliveredBeforeTheRead = keyDelivered
    answer.complete("0|0|status")
    testScheduler.advanceUntilIdle()

    assertFalse(deliveredBeforeTheRead)
    assertTrue(keyDelivered)
    assertEquals(listOf("status" to true), remembered)
  }

  @Test
  fun `keys after an activating key wait with it until its section is read, then reach the page in order`() =
    runTest {
      val answer = CompletableDeferred<String?>()
      val taps = SectionTaps(
        this, 2f, 8f, 500L,
        evaluate = { answer.await() },
        repeatChoice = { _, _ -> false },
        toggles = SectionToggles.of(motion = null),
        targeting = TapTargeting.UnderThePointer,
      )
      val delivered = mutableListOf<String>()
      val keys = HeldKeys<String> { delivered += it }
      val enter = SectionRead(taps::activateFocused)

      val passedBefore = keys.hold("tab", readFirst = null)
      keys.hold("enter down", enter)
      keys.hold("enter up", readFirst = null)
      keys.hold("enter down again", enter)
      testScheduler.advanceUntilIdle()
      val deliveredBeforeTheRead = delivered.toList()
      answer.complete("0|0|status")
      testScheduler.advanceUntilIdle()

      assertFalse(passedBefore)
      assertEquals(emptyList(), deliveredBeforeTheRead)
      assertEquals(listOf("enter down", "enter up", "enter down again"), delivered)
    }

  @Test
  fun `a sample reads as the section, whether it was open, and the page's height once it closes`() {
    val open = assertIs<SectionHit.Closing>(SectionHit.parse("1|40|notes|more"))
    val closed = SectionHit.parse("0|0|status")

    assertEquals("notes|more", open.id)
    assertEquals(80, open.closedPagePx(density = 2f))
    assertIs<SectionHit.Opening>(closed)
    assertEquals(false, closed.open)
    assertNull(SectionHit.parse(""))
    assertNull(SectionHit.parse("x|0|status"))
    assertNull(SectionHit.parse("1|tall|status"))
    assertNull(SectionHit.parse("1|0|status"))
  }

  @Test
  fun `a coordinated tap with delayed hit test holds both duplicate sections until onApply closes them together`() =
    runTest {
      val sample = CompletableDeferred<String?>()
      val dom = FakeDuplicateDetailsDom(firstOpen = true, secondOpen = true)
      val applyGate = CompletableDeferred<Unit>()
      val taps = SectionTaps(
        this, 1f, 8f, 500L,
        evaluate = { script ->
          if (script.contains(".open =")) {
            dom.applyScript(script)
            null
          } else {
            sample.await()
          }
        },
        repeatChoice = { _, _ -> true },
        toggles = SectionToggles.of(motion = null),
        targeting = TapTargeting.UnderThePointer,
        onApply = { apply ->
          applyGate.await()
          apply()
        },
      )

      taps.start(Offset.Zero, 0L)
      val tap = assertNotNull(taps.finish(Offset.Zero, 30L))
      assertFalse(tap.decided)
      assertEquals(true to true, dom.states)

      sample.complete("1|120|status")
      val hit = assertNotNull(tap.awaitDecided())
      assertEquals("status", hit.id)
      tap.commitCoordinated()
      testScheduler.runCurrent()
      assertEquals(true to true, dom.states)

      applyGate.complete(Unit)
      testScheduler.advanceUntilIdle()
      assertEquals(false to false, dom.states)
    }

  @Test
  fun `a retargeted near-miss tap under reduced motion keeps frozen picture until duplicates apply`() =
    runTest {
      val dom = FakeDuplicateDetailsDom(firstOpen = true, secondOpen = true)
      val drawn = CompletableDeferred<Unit>()
      val applyGate = CompletableDeferred<Unit>()
      var frozen = false
      val taps = SectionTaps(
        this, 1f, 8f, 500L,
        evaluate = { script ->
          when {
            script.contains(".open =") -> {
              dom.applyScript(script)
              null
            }
            script.contains("activeElement") -> "1|120|status"
            else -> ""
          }
        },
        repeatChoice = { _, _ -> true },
        toggles = SectionToggles.of(motion = null),
        targeting = TapTargeting.RetargetedByThePage { drawn.await() },
        onApply = { apply ->
          applyGate.await()
          apply()
          frozen = false
        },
      )

      taps.start(Offset.Zero, 0L)
      val tap = assertNotNull(taps.finish(Offset.Zero, 30L))
      assertNull(tap.section)
      frozen = true
      dom.firstOpen = false
      tap.commitNative(onNoRetarget = { frozen = false })
      drawn.complete(Unit)
      testScheduler.runCurrent()

      assertTrue(frozen)
      assertEquals(false to true, dom.states)

      applyGate.complete(Unit)
      testScheduler.advanceUntilIdle()
      assertFalse(frozen)
      assertEquals(false to false, dom.states)
    }

  @Test
  fun `a geometric miss that toggles nothing unfreezes immediately`() = runTest {
    var frozen = true
    val taps = SectionTaps(
      this, 1f, 8f, 500L,
      evaluate = { "" },
      repeatChoice = { _, _ -> false },
      toggles = SectionToggles.of(motion = null),
      targeting = TapTargeting.RetargetedByThePage {},
    )

    taps.start(Offset.Zero, 0L)
    val tap = assertNotNull(taps.finish(Offset.Zero, 30L))
    tap.commitNative(onNoRetarget = { frozen = false })
    testScheduler.advanceUntilIdle()

    assertFalse(frozen)
  }

  @OptIn(ExperimentalTestApi::class)
  @HeavyUi
  @Test
  fun `two quick coordinated taps on different sections both reach the live DOM when the first is superseded`() =
    runComposeUiTest {
      val harness = CoordinatedDomHarness()
      setContent { harness.Content() }
      waitForIdle()

      val firstGen = harness.reveal.begin()!!
      val firstSnap = firstGen.joinSnapshot()
      runOnIdle {
        harness.liveReveal = firstGen.claimLive()
        harness.blockStates = mapOf(BlockKind.Html("Status") to true)
      }
      waitForIdle()
      harness.reveal.seal(firstGen)
      waitForIdle()
      assertEquals(mapOf(harness.statusId to false, harness.notebookId to false), harness.dom)

      val secondGen = harness.reveal.begin()!!
      val secondSnap = secondGen.joinSnapshot()
      runOnIdle {
        harness.liveReveal = secondGen.claimLive()
        harness.blockStates = mapOf(BlockKind.Html("Status") to true, BlockKind.Html("Notebook") to true)
      }
      waitForIdle()
      harness.reveal.seal(secondGen)
      firstSnap.cancel()
      secondSnap.cancel()
      waitForIdle()

      assertEquals(mapOf(harness.statusId to true, harness.notebookId to true), harness.dom)
    }

  @OptIn(ExperimentalTestApi::class)
  @HeavyUi
  @Test
  fun `two quick toggles through rememberShownBlockStates deliver both changes to the live DOM`() =
    runComposeUiTest {
      val harness = StagedCoordinatedDomHarness()
      setContent { harness.Content() }
      mainClock.autoAdvance = false
      advanceFramesUntil { harness.shown != null }

      runOnIdle { harness.shown!!.visible.toggle(BlockKind.Html("Status"), defaultOpen = false) }
      advanceFramesUntil { harness.tickets.size == 1 }
      assertEquals(mapOf(harness.statusId to false, harness.notebookId to false), harness.dom)

      runOnIdle { harness.shown!!.visible.toggle(BlockKind.Html("Notebook"), defaultOpen = false) }
      advanceFramesUntil { harness.tickets.size == 2 }
      assertEquals(mapOf(harness.statusId to false, harness.notebookId to false), harness.dom)

      harness.releaseSecondSnapshot.complete(Unit)
      advanceFramesUntil {
        harness.dom[harness.statusId] == true && harness.dom[harness.notebookId] == true
      }

      assertTrue(harness.shown!!.visible.isOpen(BlockKind.Html("Status"), defaultOpen = false))
      assertTrue(harness.shown!!.visible.isOpen(BlockKind.Html("Notebook"), defaultOpen = false))
    }

  @OptIn(ExperimentalTestApi::class)
  private fun ComposeUiTest.advanceFramesUntil(maxFrames: Int = 30, condition: () -> Boolean) {
    repeat(maxFrames) {
      if (condition()) return
      mainClock.advanceTimeByFrame()
    }
    assertTrue(condition(), "Condition not reached within $maxFrames frames")
  }

  private class StagedCoordinatedDomHarness {
    private val chatId = Uuid.random()
    private val html = "<style>.s{display:grid;}</style>" +
      "<details class=\"s\"><summary>Status</summary>A</details>" +
      "<details class=\"s\"><summary>Notebook</summary>B</details>"
    private val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(html))
    private val details = indexWebDetails(rendered.tree, "Details")
    val statusId = details.kinds.entries.single { it.value.summary == "Status" }.key
    val notebookId = details.kinds.entries.single { it.value.summary == "Notebook" }.key
    val dom = mutableMapOf(statusId to false, notebookId to false)
    val reveal = SectionReveal()
    val tickets = mutableListOf<RevealTicket>()
    val releaseSecondSnapshot = CompletableDeferred<Unit>()
    var shown: ShownBlockStates? = null
    private var nextRevision = 1L
    private val appliedRegex = Regex("""details\[$DETAIL_KEY="([^"]+)"][^;]*\.open = (true|false)\);""")
    private val env = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF000000.toInt()),
      fontSizeCssPx = 16f,
      density = 1f,
      widthPx = 320,
      loadImages = false,
    )
    private val renderer = Any()

    @Composable
    fun Content() {
      val currentShown = rememberShownBlockStates(chatId, ChatDisplayState(), reveal) {
        it.onSaved(nextRevision++)
      }
      shown = currentShown
      val generation = currentShown.generation
      val liveReveal = remember(generation) { generation?.claimLive() }
      val ticket = remember(generation) { generation?.joinSnapshot()?.also { tickets += it } }
      val ticketIndex = remember(ticket) { tickets.size }
      LaunchedEffect(ticket) {
        if (ticket == null) return@LaunchedEffect
        if (ticketIndex == 2) {
          releaseSecondSnapshot.await()
          ticket.awaitReveal()
        }
      }
      LaunchedEffect(generation) {
        if (generation != null) reveal.seal(generation)
      }
      val sections = LiveSections(details, currentShown.staged)
      val latestSections = rememberUpdatedState(sections)
      val latestLive = rememberUpdatedState(liveReveal)
      val request = remember {
        LiveWebRequest(
          page = WebPage(html = html, remoteImages = AllowedWebImages.Empty),
          environment = env,
          javaScriptRequested = false,
          sections = SectionInput(latestSections, SectionToggles.of(motion = null), latestLive),
        )
      }
      request.rememberSectionTaps(
        renderer = renderer,
        targeting = TapTargeting.UnderThePointer,
        onApply = { live, apply ->
          apply()
          live?.release()
        },
      ) { script ->
        appliedRegex.findAll(script).forEach { match ->
          dom[match.groupValues[1]] = match.groupValues[2].toBoolean()
        }
        null
      }
    }
  }

  private class CoordinatedDomHarness {
    private val html = "<style>.s{display:grid;}</style>" +
      "<details class=\"s\"><summary>Status</summary>A</details>" +
      "<details class=\"s\"><summary>Notebook</summary>B</details>"
    private val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(html))
    private val details = indexWebDetails(rendered.tree, "Details")
    val statusId = details.kinds.entries.single { it.value.summary == "Status" }.key
    val notebookId = details.kinds.entries.single { it.value.summary == "Notebook" }.key
    val dom = mutableMapOf(statusId to false, notebookId to false)
    val reveal = SectionReveal()
    var blockStates by mutableStateOf(mapOf<BlockKind, Boolean>())
    var liveReveal by mutableStateOf<LiveReveal?>(null)
    private val appliedRegex = Regex("""details\[$DETAIL_KEY="([^"]+)"][^;]*\.open = (true|false)\);""")
    private val env = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF000000.toInt()),
      fontSizeCssPx = 16f,
      density = 1f,
      widthPx = 320,
      loadImages = false,
    )
    private val renderer = Any()

    @Composable
    fun Content() {
      val sections = LiveSections(details, BlockStates(blockStates) { _, _ -> })
      val latestSections = rememberUpdatedState(sections)
      val latestLive = rememberUpdatedState(liveReveal)
      val request = remember {
        LiveWebRequest(
          page = WebPage(html = html, remoteImages = AllowedWebImages.Empty),
          environment = env,
          javaScriptRequested = false,
          sections = SectionInput(latestSections, SectionToggles.of(motion = null), latestLive),
        )
      }
      request.rememberSectionTaps(
        renderer = renderer,
        targeting = TapTargeting.UnderThePointer,
        onApply = { live, apply ->
          apply()
          live?.release()
        },
      ) { script ->
        appliedRegex.findAll(script).forEach { match ->
          dom[match.groupValues[1]] = match.groupValues[2].toBoolean()
        }
        null
      }
    }
  }

  private class FakeDuplicateDetailsDom(var firstOpen: Boolean, var secondOpen: Boolean) {
    val states: Pair<Boolean, Boolean> get() = firstOpen to secondOpen

    fun applyScript(script: String) {
      val open = script.contains(".open = true")
      val skipTapped = script.contains(":not([${SectionTapScripts.TAPPED}])")
      if (!skipTapped) firstOpen = open
      secondOpen = open
    }
  }

  @Test
  fun `the deferred returned by start completes only on that press sample and surfaces null on evaluation error`() =
    runTest {
      val applyGate = CompletableDeferred<String?>()
      val pressGate = CompletableDeferred<String?>()
      var calls = 0
      val taps = SectionTaps(
        this, 1f, 8f, 500L,
        evaluate = {
          when (++calls) {
            1 -> applyGate.await()
            2 -> pressGate.await()
            else -> null
          }
        },
        repeatChoice = { _, _ -> false },
        toggles = SectionToggles.of(motion = null),
        targeting = TapTargeting.UnderThePointer,
      )
      val applyJob = launch(start = CoroutineStart.UNDISPATCHED) {
        taps.applyChoices(mapOf("status" to true))
      }
      val sample = taps.start(Offset.Zero, 0L)
      applyGate.complete("")
      applyJob.join()
      assertFalse(sample.isCompleted)

      pressGate.complete("1|40|status")
      assertEquals("1|40|status", sample.await())

      val failedSample = taps.start(Offset.Zero, 100L)
      assertNull(failedSample.await())
    }

  private fun tapsSampling(scope: CoroutineScope, sample: suspend () -> String?) = SectionTaps(
    scope, 2f, 8f, 500L,
    evaluate = { sample() },
    repeatChoice = { _, _ -> false },
    toggles = SectionToggles.of(motion = null),
    targeting = TapTargeting.UnderThePointer,
  )
}
