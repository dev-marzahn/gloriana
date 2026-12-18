package dev.marzahn.gloriana.ui.rendering.web.live

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.ui.rendering.web.LiveWebViewEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertTrue

private const val SCRIPTS_REQUIRED_API = 37
private const val COMPOSE_SAFE_HEIGHT_BOUND = 16_383
private const val HARMLESS_SCRIPT = "<script>document.title = 'ran';</script>"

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
    assertBubbleFollowsThePage(STYLED_SECTION, JavaScriptPolicy())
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
      STYLED_SECTION + HARMLESS_SCRIPT,
      JavaScriptPolicy(level = JavaScriptLevel.Everywhere, gateAllowed = gateAllowed),
      expectedTitle = "ran",
    )
  }

  @Test
  fun aLivePageShrinksBelowItsSnapshotWhenAnOpenSectionCloses() {
    val coordinator = LiveWebCoordinator()
    val openSection = STYLED_SECTION.replace("<details ", "<details open ")
    val snapshotHeight = message.goLive(openSection, JavaScriptPolicy(), coordinator)

    message.tapSummary()
    message.awaitHeight { it < snapshotHeight / OPEN_SECTION_GROWTH }
  }

  @Test
  fun oversizedContentHasABoundedScrollableViewport() {
    val markup = STYLED_SECTION.replace(SECTION_TEXT, "<div style='height:300000px'>Tall</div>")
    val baseline = message.goLive(markup, JavaScriptPolicy(), LiveWebCoordinator())
    message.tapSummary()
    message.awaitHeight { it > baseline * OPEN_SECTION_GROWTH }
    assertTrue(message.messageHeight() < COMPOSE_SAFE_HEIGHT_BOUND)
    assertTrue(message.webView()?.scrollable == true)
    message.tapSummary()
    message.awaitHeight { abs(it - baseline) <= HEIGHT_TOLERANCE_PX }
  }

  private fun assertBubbleFollowsThePage(markup: String, javaScript: JavaScriptPolicy, expectedTitle: String? = null) {
    val coordinator = LiveWebCoordinator()
    val snapshotHeight = message.goLive(markup, javaScript, coordinator)
    if (expectedTitle != null) assertEquals(expectedTitle, message.webView()?.title)

    message.tapSummary()
    message.awaitHeight { it > snapshotHeight * OPEN_SECTION_GROWTH }

    message.tapSummary()
    message.awaitHeight { abs(it - snapshotHeight) <= HEIGHT_TOLERANCE_PX }

    message.tapSummary()
    message.awaitHeight { it > snapshotHeight * OPEN_SECTION_GROWTH }
    coordinator.clear()
    message.awaitHeight { abs(it - snapshotHeight) <= HEIGHT_TOLERANCE_PX }
    assertTrue(coordinator.activeToken.value == null)
  }
}
