package dev.marzahn.gloriana.ui.rendering.web.live

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.ui.components.WindowFocusHost
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.LiveWebViewEnvironment
import dev.marzahn.gloriana.ui.rendering.web.awaitVisualState
import dev.marzahn.gloriana.ui.rendering.web.document.CssEasing
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import dev.marzahn.gloriana.ui.rendering.web.snapshots.AndroidSnapshotBudget
import dev.marzahn.gloriana.ui.rendering.web.snapshots.AndroidSnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.rendering.web.snapshots.PageReader
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.Tier2SnapshotMessage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.WebTierDisplay
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.test.assertEquals
import kotlin.test.assertIs

internal const val WAIT_MS = 20_000L
internal const val HEIGHT_TOLERANCE_PX = 3
internal const val OPEN_SECTION_GROWTH = 3
private const val MESSAGE_TAG = "web-message"
private const val SUMMARY_LABEL_X_CSS_PX = 16
private const val SECTION_LINES = 40

internal val SECTION_TEXT = (1..SECTION_LINES).joinToString("<br>") { "Line $it of the section." }
internal val STYLED_SECTION =
  "<style>.s{color:inherit;}</style><details class=\"s\"><summary>Status</summary>$SECTION_TEXT</details>"

internal class LiveWebMessageDriver(
  private val compose: AndroidComposeTestRule<*, ComponentActivity>,
  private val env: LiveWebViewEnvironment,
) {
  private val height = MutableStateFlow(0)
  private val shownHeights = mutableListOf<HeightSample>()
  private var recordedSpatialEasing: CssEasing? = null
  val spatialEasing: CssEasing get() = checkNotNull(recordedSpatialEasing) { "No live page rendered yet" }
  private val delegate = AndroidSnapshotRenderer(env.pool)
  private val drawnHeight = MutableStateFlow(0)
  private val renderer = object : SnapshotRenderer {
    override suspend fun render(request: SnapshotRequest): SnapshotResult = delegate.render(request).also {
      if (request.offsetYPx == 0) drawnHeight.value = assertIs<SnapshotResult.Ready>(it).bitmap.contentHeightPx
    }
  }

  fun goLive(
    markup: String,
    javaScript: JavaScriptPolicy,
    coordinator: LiveWebCoordinator,
    reducedMotion: Boolean? = null,
    container: @Composable (@Composable () -> Unit) -> Unit = { message -> ScrollingColumn(message) },
  ): Int {
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(markup))
    compose.setContent {
      GlorianaTheme(
        WidthClass.of(400.dp),
        reducedMotion = reducedMotion ?: dev.marzahn.gloriana.ui.theme.rememberReducedMotion(),
      ) {
        recordedSpatialEasing = SectionMotion.of(GlorianaTheme.motion).spatial
        WindowFocusHost { hostModifier ->
          androidx.compose.foundation.layout.Box(hostModifier) {
            val states = rememberLocalBlockStates()
            container {
              WebMessage(env, rendered, javaScript, coordinator, renderer, states) {
                height.value = it
                shownHeights += HeightSample(it, SystemClock.uptimeMillis())
              }
            }
          }
        }
      }
    }
    compose.waitUntil(WAIT_MS) { compose.activity.hasWindowFocus() }
    awaitHeight { it > 0 && it == drawnHeight.value }
    val snapshotHeight = messageHeight
    compose.onNode(hasClickAction() and hasTestTag("page")).performSemanticsAction(SemanticsActions.OnClick)
    awaitView { it?.shown == true }
    runBlocking { livePage.awaitVisualState() }
    awaitHeight { abs(it - snapshotHeight) <= HEIGHT_TOLERANCE_PX }
    return snapshotHeight
  }

  fun awaitHeight(matches: (Int) -> Boolean) {
    compose.waitUntil(WAIT_MS) { matches(height.value) }
    compose.waitForIdle()
  }

  fun heightSamplesWhile(action: () -> Unit): List<HeightSample> {
    compose.runOnIdle {
      shownHeights.clear()
      shownHeights += HeightSample(height.value, SystemClock.uptimeMillis())
    }
    action()
    return compose.runOnIdle { shownHeights.toList() }
  }

  data class Page(val shown: Boolean, val focused: Boolean, val title: String?, val scrollable: Boolean)

  val shownPage: Page? get() = compose.runOnUiThread { observedPage }

  val livePage: WebView get() = compose.runOnUiThread { checkNotNull(findWebView(compose.activity.window.decorView)) }

  private val observedPage: Page?
    get() = findWebView(compose.activity.window.decorView)?.let {
      Page(it.isShown, it.hasFocus(), it.title, it.canScrollVertically(1))
    }

  fun awaitView(matches: (Page?) -> Boolean) {
    val reached = AtomicBoolean()
    val listener = ViewTreeObserver.OnPreDrawListener {
      if (matches(observedPage)) reached.set(true)
      true
    }
    compose.runOnUiThread {
      compose.activity.window.decorView.viewTreeObserver.addOnPreDrawListener(listener)
      listener.onPreDraw()
    }
    try {
      compose.waitUntil(WAIT_MS, reached::get)
    } finally {
      compose.runOnUiThread {
        compose.activity.window.decorView.viewTreeObserver.removeOnPreDrawListener(listener)
      }
    }
  }

  fun awaitExpandedSnapshot(baseline: Int) {
    awaitView { it == null }
    compose.waitUntil(WAIT_MS) {
      val node = compose.onAllNodes(hasClickAction() and hasTestTag("page")).fetchSemanticsNodes().singleOrNull()
      drawnHeight.value > baseline * OPEN_SECTION_GROWTH && node?.size?.height == drawnHeight.value
    }
  }

  fun assertReturnedSnapshot(expectedHeight: Int) {
    val snapshot = compose.onNode(hasClickAction() and hasTestTag("page")).assertIsDisplayed()
    assertEquals(expectedHeight, snapshot.fetchSemanticsNode().size.height)
    val pixels = snapshot.captureToImage().toPixelMap()
    assertEquals(expectedHeight, pixels.height)
    assertEquals(Color.Green, pixels[pixels.width / 2, pixels.height - HEIGHT_TOLERANCE_PX])
  }

  fun activateStatus(expectedState: String) {
    compose.onNodeWithContentDescription("Status")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expectedState))
      .performSemanticsAction(SemanticsActions.OnClick)
  }

  fun pressEnterOnSummary() {
    val page = livePage
    compose.runOnUiThread { page.requestFocus() }
    awaitView { it?.focused == true }
    runBlocking(Dispatchers.Main) {
      val focused = PageReader(page).read(
        "(() => { const s = document.querySelector('summary'); s.focus();" +
          " return document.activeElement ? document.activeElement.tagName : null; })()",
      )
      assertEquals("SUMMARY", focused)
    }
    compose.runOnUiThread {
      val frame = page.parent as View
      frame.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
      frame.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
    }
  }

  fun tapSnapshotSection(label: String) {
    awaitView { it == null }
    compose.onNodeWithContentDescription(label).performTouchInput { click() }
  }

  fun tapLiveSummary(at: SummaryTap = SummaryTap.OnTheRow): Long {
    val page = compose.runOnUiThread {
      checkNotNull(findWebView(compose.activity.window.decorView)?.takeIf { it.isShown }) { "No live page shown" }
    }
    val summary = page.summaryInWindow(at)
    val message = compose.onNodeWithTag(MESSAGE_TAG).fetchSemanticsNode().positionInWindow
    val tapAtMs = SystemClock.uptimeMillis()
    compose.onNodeWithTag(MESSAGE_TAG).performTouchInput { click(summary - message) }
    return tapAtMs
  }

  val messageHeight: Int get() = compose.onNodeWithTag("page").fetchSemanticsNode().size.height

  fun assertMessageShown() {
    compose.onNodeWithTag(MESSAGE_TAG).assertIsDisplayed()
  }
}

internal enum class SummaryTap { OnTheRow, AboveTheRow }

private fun WebView.summaryInWindow(at: SummaryTap): Offset = runBlocking(Dispatchers.Main) {
  val origin = IntArray(2).also(::getLocationInWindow)
  val density = resources.displayMetrics.density
  val row = PageReader(this@summaryInWindow).read(
    "(() => { const r = document.querySelector('summary').getBoundingClientRect();" +
      " return r.left + ',' + r.top + ',' + r.height; })()",
  )
  val (left, top, height) = checkNotNull(row).split(',').map(String::toFloat)
  val y = when (at) {
    SummaryTap.OnTheRow -> top + height / 2
    SummaryTap.AboveTheRow -> top / 2
  }
  check(y >= 0 && (at == SummaryTap.OnTheRow || top > 0)) { "No room above the summary to tap" }
  Offset(origin[0] + (left + SUMMARY_LABEL_X_CSS_PX) * density, origin[1] + y * density)
}

internal fun WebView.atTheDocumentsExtent(heightPx: Int): Boolean = runBlocking(Dispatchers.Main) {
  val extentCssPx = PageReader(this@atTheDocumentsExtent).read("String(${PageExtent.CSS_PX})")
  heightPx == ceil(checkNotNull(extentCssPx).toFloat() * resources.displayMetrics.density).toInt()
}

internal fun WebView.removeTheTallBlock() = runBlocking(Dispatchers.Main) {
  PageReader(this@removeTheTallBlock).read("document.querySelector('.tall').remove()")
}

internal fun WebView.firstSectionOpen(): Boolean = runBlocking(Dispatchers.Main) {
  awaitVisualState()
  PageReader(this@firstSectionOpen).read("String(document.querySelector('details').open)") == "true"
}

internal fun WebView.summaryFill(): String? = runBlocking(Dispatchers.Main) {
  awaitVisualState()
  PageReader(this@summaryFill).read("getComputedStyle(document.querySelector('summary')).backgroundColor")
}

internal fun WebView.summaryFocusedByKeyboard(): Boolean = runBlocking(Dispatchers.Main) {
  awaitVisualState()
  val focused = "String(document.activeElement.matches('summary:focus-visible'))"
  PageReader(this@summaryFocusedByKeyboard).read(focused) == "true"
}

internal fun WebView.everySectionOpen(): Boolean = runBlocking(Dispatchers.Main) {
  awaitVisualState()
  val everyOpen = "String([...document.querySelectorAll('details')].every(d => d.open))"
  PageReader(this@everySectionOpen).read(everyOpen) == "true"
}

internal fun findWebView(view: View): WebView? = when (view) {
  is WebView -> view
  is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findWebView(view.getChildAt(it)) }
  else -> null
}

@Composable
private fun ScrollingColumn(message: @Composable () -> Unit) {
  Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
    message()
  }
}

@Composable
private fun WebMessage(
  env: LiveWebViewEnvironment,
  rendered: RenderedMessage.Rendered,
  javaScript: JavaScriptPolicy,
  coordinator: LiveWebCoordinator,
  renderer: SnapshotRenderer,
  states: dev.marzahn.gloriana.ui.rendering.blocks.BlockStates,
  onHeight: (Int) -> Unit,
) {
  Tier2SnapshotMessage(
    rendered = rendered,
    style = TextStyle(fontSize = 16.sp),
    color = Color.Black,
    loadImages = false,
    modifier = Modifier.testTag(MESSAGE_TAG),
    contentModifier = Modifier.testTag("page").onSizeChanged { onHeight(it.height) },
    display = WebTierDisplay(
      javaScript = javaScript,
      blockStates = states,
    ),
    renderer = renderer,
    cache = remember { SnapshotCache(AndroidSnapshotBudget(env.context)) },
    liveCoordinator = coordinator,
    liveHost = remember { AndroidLiveWebViewHost(env.pool) },
  )
}
