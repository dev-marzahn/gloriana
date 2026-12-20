package dev.marzahn.gloriana.ui.rendering.web.live

import android.view.KeyEvent
import android.view.View
import android.webkit.WebView
import androidx.activity.ComponentActivity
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
import kotlin.test.assertNotEquals

private const val NO_FILL = "rgba(0, 0, 0, 0)"

class AndroidLiveSummaryFillDeviceTest {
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
  fun aTouchTapLeavesTheSummaryInItsRestingFillAfterOpeningAndClosing() {
    val baseline = message.goLive(STYLED_SECTION, JavaScriptPolicy(), LiveWebCoordinator())
    val page = message.livePage

    message.tapLiveSummary()
    message.awaitHeight { it > baseline * OPEN_SECTION_GROWTH }
    assertEquals(NO_FILL, page.summaryFill(), "Filled after the open tap")

    message.tapLiveSummary()
    message.awaitHeight { abs(it - baseline) <= HEIGHT_TOLERANCE_PX }
    assertEquals(NO_FILL, page.summaryFill(), "Filled after the close tap")
  }

  @Test
  fun aSummaryFocusedByTheKeyboardShowsItsFill() {
    message.goLive(STYLED_SECTION, JavaScriptPolicy(), LiveWebCoordinator())
    val page = message.livePage

    compose.runOnUiThread { page.tabInto() }

    compose.waitUntil(WAIT_MS) { page.summaryFocusedByKeyboard() }
    val focusedFill = checkNotNull(page.summaryFill()) { "Could not read the focused summary fill" }
    assertNotEquals(NO_FILL, focusedFill)
  }
}

private fun WebView.tabInto() {
  requestFocus()
  val frame = parent as View
  frame.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB))
  frame.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB))
}
