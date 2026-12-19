package dev.marzahn.gloriana.ui.rendering.web.live

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.ui.rendering.web.LiveWebViewEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val SCRIPTS_REQUIRED_API = 37
private const val COMPOSE_SAFE_HEIGHT_BOUND = 16_383
private val TOGGLE_PROBE = STYLED_SECTION.replace("<details ", "<details ontoggle=\"document.title='toggled'\" ")

class AndroidLivePageHeightDeviceTest {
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
  fun aLivePageGrowsWithAnOpenedSectionAndShrinksBackWithScriptsOff() {
    assertBubbleFollowsThePage(JavaScriptPolicy(), scriptsRun = false)
  }

  @Test
  fun aLivePageGrowsWithAnOpenedSectionAndShrinksBackWithScriptsOn() {
    val gateAllowed = runBlocking { env.gate.evaluate().isAllowed }
    if (Build.VERSION.SDK_INT >= SCRIPTS_REQUIRED_API) {
      assertTrue(gateAllowed, "The API 37+ test target must exercise scripts-on resizing")
    } else {
      assumeTrue("Installed WebView did not pass the script gate", gateAllowed)
    }
    assertBubbleFollowsThePage(
      JavaScriptPolicy(level = JavaScriptLevel.Everywhere, gateAllowed = gateAllowed),
      scriptsRun = true,
    )
  }

  @Test
  fun accessibilityActivationSurvivesReturningToTheSnapshot() {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    val coordinator = LiveWebCoordinator()
    val baseline = message.goLive(STYLED_SECTION, JavaScriptPolicy(), coordinator)
    fun status(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
      if (node.text?.contains("Status") == true || node.contentDescription?.contains("Status") == true) {
        return generateSequence(node) { it.parent }.firstOrNull { it.isClickable }
      }
      return (0 until node.childCount).firstNotNullOfOrNull { node.getChild(it)?.let(::status) }
    }
    var summary: AccessibilityNodeInfo? = null
    compose.waitUntil(WAIT_MS) {
      summary = automation.rootInActiveWindow?.let(::status)
      summary != null
    }
    val row = checkNotNull(summary)
    assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_CLICK), "Click refused on ${row.className}")
    message.awaitHeight { it > baseline * OPEN_SECTION_GROWTH }
    coordinator.clear()
    message.awaitExpandedSnapshot(baseline)
  }

  @Test
  fun keyboardActivationSurvivesReturningToTheSnapshot() {
    val coordinator = LiveWebCoordinator()
    val baseline = message.goLive(STYLED_SECTION, JavaScriptPolicy(), coordinator)
    message.pressEnterOnSummary()
    message.awaitHeight { it > baseline * OPEN_SECTION_GROWTH }
    coordinator.clear()
    message.awaitExpandedSnapshot(baseline)
  }

  @Test
  fun closingScriptOpenedDuplicatesAppliesEvenWhenAlreadyRememberedClosed() {
    assumeTrue(runBlocking { env.gate.evaluate().isAllowed })
    val markup = STYLED_SECTION.replace("<details ", "<details open ").repeat(2) +
      "<script>document.addEventListener('toggle', function reopen() {" +
      "const rows = [...document.querySelectorAll('details')];" +
      "if (rows.some(row => row.open)) return;" +
      "document.removeEventListener('toggle', reopen, true);" +
      "rows.forEach(row => row.open = true); document.title = 'reopened';" +
      "}, true);</script>"
    val baseline = message.goLive(
      markup, JavaScriptPolicy(level = JavaScriptLevel.Everywhere, gateAllowed = true), LiveWebCoordinator(),
    )
    val page = compose.runOnUiThread { checkNotNull(findWebView(compose.activity.window.decorView)) }
    message.tapLiveSummary()
    message.awaitView { it?.title == "reopened" }
    assertTrue(page.everySectionOpen(), "The script's reopen did not leave both rows open")
    message.tapLiveSummary()
    message.awaitHeight { it < baseline / OPEN_SECTION_GROWTH }
  }

  @Test
  fun aTapJustAboveTheSummaryIsRememberedExactlyWhenItTogglesTheSection() {
    val coordinator = LiveWebCoordinator()
    val baseline = message.goLive(STYLED_SECTION, JavaScriptPolicy(), coordinator)
    val page = compose.runOnUiThread { checkNotNull(findWebView(compose.activity.window.decorView)) }

    message.tapLiveSummary(SummaryTap.AboveTheRow)
    compose.waitForIdle()
    val toggled = page.firstSectionOpen()
    coordinator.clear()

    if (toggled) {
      message.awaitExpandedSnapshot(baseline)
    } else {
      message.awaitView { it == null }
      message.awaitHeight { abs(it - baseline) <= HEIGHT_TOLERANCE_PX }
    }
  }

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
    val lowestWhileClosing = message.lowestHeightWhile {
      message.tapLiveSummary()
      message.awaitHeight { abs(it - baseline) <= HEIGHT_TOLERANCE_PX }
    }
    assertTrue(lowestWhileClosing >= baseline - HEIGHT_TOLERANCE_PX, "shrank to $lowestWhileClosing px")
  }

  private fun assertBubbleFollowsThePage(javaScript: JavaScriptPolicy, scriptsRun: Boolean) {
    val coordinator = LiveWebCoordinator()
    val snapshotHeight = message.goLive(TOGGLE_PROBE, javaScript, coordinator)

    message.tapLiveSummary()
    message.awaitHeight { it > snapshotHeight * OPEN_SECTION_GROWTH }

    message.tapLiveSummary()
    message.awaitHeight { abs(it - snapshotHeight) <= HEIGHT_TOLERANCE_PX }

    message.tapLiveSummary()
    message.awaitHeight { it > snapshotHeight * OPEN_SECTION_GROWTH }
    assertEquals(scriptsRun, message.shownPage?.title == "toggled")
    coordinator.clear()
    message.awaitExpandedSnapshot(snapshotHeight)
    if (scriptsRun) message.tapSnapshotSection("Status") else message.activateStatus("Expanded")
    message.awaitHeight { abs(it - snapshotHeight) <= HEIGHT_TOLERANCE_PX }
    assertTrue(coordinator.activeToken.value == null)
  }
}
