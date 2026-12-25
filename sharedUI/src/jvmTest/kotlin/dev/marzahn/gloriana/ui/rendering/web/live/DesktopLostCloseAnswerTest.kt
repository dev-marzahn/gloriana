package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.ui.rendering.web.DesktopViewport
import dev.marzahn.gloriana.ui.rendering.web.RawPaintFrame
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.rendering.web.evaluateOnceInPageOrNull
import dev.marzahn.gloriana.ui.rendering.web.fakeDesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.seconds

private const val WIDTH_PX = 100
private const val OPEN_PX = 300
private const val CLOSED_PX = 120
private const val CLOSE = "close the section"

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopLostCloseAnswerTest {
  private class PageLosingFirstAnswerTo(private val lost: String) {
    private var closed = false
    private var lossPending = true

    fun answer(params: String?): CompletableFuture<String> {
      val call = Json.parseToJsonElement(requireNotNull(params)).jsonObject
      val script = call.getValue("expression").jsonPrimitive.content
      if (CLOSE in script) closed = true
      val heightPx = if (closed) CLOSED_PX else OPEN_PX
      val value = if (script == PageExtent.READ) heightPx else closed
      if (lossPending && lost in script) {
        lossPending = false
        return CompletableFuture()
      }
      return CompletableFuture.completedFuture("""{"result":{"value":"$value"}}""")
    }
  }

  private fun assertRowsCloseTogetherWhenLosing(lost: String) = runTest {
    val page = PageLosingFirstAnswerTo(lost)
    val renderer = fakeDesktopWebRenderer { _, params -> page.answer(params) }
    val session = DesktopLiveSession(clock = testTimeSource)
    val frames = Channel<ReceivedFrame>(Channel.CONFLATED)
    val repaintRequests = Channel<Unit>(Channel.CONFLATED)
    val paintingSurface = object : LiveViewportSurface by renderer {
      private var heightPx = OPEN_PX

      override fun configureViewport(viewport: DesktopViewport) {
        heightPx = viewport.logicalHeight
      }

      override fun invalidate() {
        val raw = RawPaintFrame(ByteArray(WIDTH_PX * heightPx * 4), WIDTH_PX, heightPx)
        frames.trySend(ReceivedFrame(raw, session.appliedStage()))
      }
    }
    val environment = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = 0),
      fontSizeCssPx = 16f,
      density = 1f,
      widthPx = WIDTH_PX,
      loadImages = false,
    )
    val viewport = LiveViewportSize(environment, initialHeightPx = OPEN_PX, toggles = null)
    session.loaded(ImageBitmap(WIDTH_PX, OPEN_PX))
    session.onCoordinatedRepaint = { repaintRequests.trySend(Unit) }
    session.tapped(SectionTap(CompletableDeferred("1|$CLOSED_PX|notes"), density = 1f))
    backgroundScope.launch { LiveFrameFollower(viewport, session, paintingSurface).follow(frames, repaintRequests) }

    val reveal = SectionReveal(scope = backgroundScope)
    val generation = assertNotNull(reveal.begin())
    val live = generation.claimLive()
    val otherRow = generation.joinSnapshot()
    val liveHeightsAsOtherRowCloses = mutableListOf<Int?>()
    backgroundScope.launch { otherRow.awaitReveal { liveHeightsAsOtherRowCloses += session.frame?.height } }
    reveal.seal(generation)
    backgroundScope.launch {
      applyCoordinatedDesktop(live, session, apply = { val _ = renderer.evaluateOnceInPageOrNull("'$CLOSE'") })
    }

    advanceTimeBy(10.seconds)
    renderer.destroy()

    assertEquals(listOf<Int?>(CLOSED_PX), liveHeightsAsOtherRowCloses)
  }

  @Test
  fun `the rows close together when the page's first height answer is lost`() =
    assertRowsCloseTogetherWhenLosing(PageExtent.READ)

  @Test
  fun `the rows close together when the page's answer on the tapped section is lost`() =
    assertRowsCloseTogetherWhenLosing(SectionTapScripts.showsTapped(open = false))

  @Test
  fun `the rows close together when the closing script's answer is lost`() =
    assertRowsCloseTogetherWhenLosing(CLOSE)
}
