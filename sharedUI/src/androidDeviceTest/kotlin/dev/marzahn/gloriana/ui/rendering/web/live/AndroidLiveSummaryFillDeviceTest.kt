package dev.marzahn.gloriana.ui.rendering.web.live

import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.marzahn.gloriana.ui.rendering.web.LiveWebViewEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.rendering.web.snapshots.PageReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val NO_FILL = "rgba(0, 0, 0, 0)"
private const val FOCUS_VISIBLE_REQUIRED_API = 37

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
    compose.waitUntil(WAIT_MS) { page.summaryFill() == NO_FILL }
    assertEquals(NO_FILL, page.summaryFill(), "Filled after the open tap")

    message.tapLiveSummary()
    message.awaitHeight { abs(it - baseline) <= HEIGHT_TOLERANCE_PX }
    compose.waitUntil(WAIT_MS) { page.summaryFill() == NO_FILL }
    assertEquals(NO_FILL, page.summaryFill(), "Filled after the close tap")
  }

  @Test
  fun aSummaryFocusedByTheKeyboardShowsItsFill() {
    message.goLive(STYLED_SECTION, JavaScriptPolicy(), LiveWebCoordinator())
    val page = message.livePage
    val supportsFocusVisible = page.supportsWhereFocusVisible()
    if (Build.VERSION.SDK_INT >= FOCUS_VISIBLE_REQUIRED_API) {
      assertTrue(supportsFocusVisible, "API 37+ WebView must support :where(summary:focus-visible)")
    } else {
      assumeTrue("Installed WebView lacks :where()/:focus-visible support", supportsFocusVisible)
    }

    compose.runOnUiThread { page.tabInto() }

    compose.waitUntil(WAIT_MS) { page.summaryFocusedByKeyboard() }
    val focusedFill = checkNotNull(page.summaryFill()) { "Could not read the focused summary fill" }
    assertNotEquals(NO_FILL, focusedFill)
  }
}

private fun WebView.supportsWhereFocusVisible(): Boolean = runBlocking(Dispatchers.Main) {
  PageReader(this@supportsWhereFocusVisible)
    .read("String(typeof CSS !== 'undefined' && CSS.supports('selector(:where(summary:focus-visible))'))") == "true"
}

private fun WebView.tabInto() {
  requestFocus()
  val frame = parent as View
  frame.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB))
  frame.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB))
}
