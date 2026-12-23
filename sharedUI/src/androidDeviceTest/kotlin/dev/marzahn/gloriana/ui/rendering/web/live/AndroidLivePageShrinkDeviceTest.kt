package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.marzahn.gloriana.ui.rendering.web.LiveWebViewEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val COMPOSE_SAFE_HEIGHT_BOUND = 16_383

class AndroidLivePageShrinkDeviceTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var env: LiveWebViewEnvironment
  private lateinit var message: LiveWebMessageDriver

  @Before
  fun setUp() = runBlocking {
    env = LiveWebViewEnvironment.create()
    message = LiveWebMessageDriver(compose, env)
  }

  @After
  fun tearDown() = runBlocking { env.close() }

  @Test
  fun aLivePageShrinksBelowItsSnapshotWhenAnOpenSectionCloses() {
    val coordinator = LiveWebCoordinator()
    val openSection = STYLED_SECTION.replace("<details ", "<details open ")
    val snapshotHeight = message.goLive(openSection, JavaScriptPolicy(), coordinator)

    message.tapLiveSummary()
    message.awaitHeight { it < snapshotHeight / OPEN_SECTION_GROWTH }
  }

  @Test
  fun oversizedContentHasABoundedScrollableViewport() {
    val markup = STYLED_SECTION.replace(SECTION_TEXT, "<div style='height:300000px'>Tall</div>")
    val baseline = message.goLive(markup, JavaScriptPolicy(), LiveWebCoordinator())
    message.tapLiveSummary()
    message.awaitHeight { it > baseline * OPEN_SECTION_GROWTH }
    assertTrue(message.messageHeight < COMPOSE_SAFE_HEIGHT_BOUND)
    assertTrue(message.shownPage?.scrollable == true)
    val lowestWhileClosing = message.shownHeightsWhile {
      message.tapLiveSummary()
      message.awaitHeight { abs(it - baseline) <= HEIGHT_TOLERANCE_PX }
    }.min()
    assertTrue(lowestWhileClosing >= baseline - HEIGHT_TOLERANCE_PX, "shrank to $lowestWhileClosing px")
  }

  @Test
  fun aLivePageFollowsTheDocumentShrinkingBelowItsViewportToItsOwnFractionalExtent() {
    val markup = STYLED_SECTION + "<div class=\"tall\" style=\"height:1500px\"></div>" +
      "<div style=\"height:10.4px\"></div>"
    val baseline = message.goLive(markup, JavaScriptPolicy(), LiveWebCoordinator())
    val page = message.livePage
    message.tapLiveSummary()
    message.awaitHeight { it > baseline }
    message.awaitHeight(page::atTheDocumentsExtent)
    page.removeTheTallBlock()
    message.awaitHeight(page::atTheDocumentsExtent)
    assertTrue(message.messageHeight < baseline, "Still ${message.messageHeight} px of $baseline px")
  }

  @Test
  fun closingSectionsThatShareASummaryShrinksToTheClosedPageWithoutGrowing() {
    val openTwins = STYLED_SECTION.replace("<details ", "<details open ").repeat(2)
    message.goLive(openTwins, JavaScriptPolicy(), LiveWebCoordinator(), reducedMotion = false)
    val closedHeight = message.snapshots.heightOf(STYLED_SECTION.repeat(2))
    val page = message.livePage
    val heights = message.shownHeightsWhile {
      message.tapLiveSummary()
      message.awaitHeight {
        it.isAbout(closedHeight) && page.everySectionClosed() && page.atTheDocumentsExtent(it)
      }
    }
    val growths = heights.zipWithNext { before, after -> after - before }
    assertTrue(growths.all { it <= HEIGHT_TOLERANCE_PX }, "Grew while closing: $heights")
    assertTrue(heights.last().isAbout(closedHeight), "Ended away from the closed page's $closedHeight px: $heights")
  }

  private fun Int.isAbout(heightPx: Int): Boolean = abs(this - heightPx) <= HEIGHT_TOLERANCE_PX

  @Test
  fun pageHeightCommitDefersReadsToLayoutUnlessCoordinated() {
    val fixtureStartHeightPx = 400
    val fixtureShrunkHeightPx = fixtureStartHeightPx / 2
    val pageHeightPx = mutableIntStateOf(fixtureStartHeightPx)

    val animated = assertIs<PageHeightCommit.InLayout>(
      pageHeightCommit(coordinated = false, heightPx = pageHeightPx),
    )
    assertEquals(fixtureStartHeightPx, animated.readPx())
    pageHeightPx.intValue = fixtureShrunkHeightPx
    assertEquals(fixtureShrunkHeightPx, animated.readPx())

    val coordinated = assertIs<PageHeightCommit.InComposition>(
      pageHeightCommit(coordinated = true, heightPx = pageHeightPx),
    )
    assertEquals(fixtureShrunkHeightPx, coordinated.heightPx)
    pageHeightPx.intValue = fixtureStartHeightPx
    assertEquals(fixtureShrunkHeightPx, coordinated.heightPx)
  }
}
