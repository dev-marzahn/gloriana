package dev.marzahn.gloriana.ui.rendering.web

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebMessageDriver
import dev.marzahn.gloriana.ui.rendering.web.snapshots.AndroidSnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.rendering.web.snapshots.PageReader
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotDocument
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val SNAPSHOTS = 20
private const val LIVE_MEASUREMENTS = 100
private const val TAPS = 20
private const val LINK_HEIGHT_CSS_PX = 120
private const val MAIN_THREAD_PULSE = "@keyframes pulse{from{color:#111}to{color:#777}}"
private const val TEXT_COLOR_ARGB = 0xFF111111.toInt()
private val WATCH_TIMEOUT: Duration = 30.seconds

private enum class CardCode(val mark: String) {
  AnimationHandler("handler-ran"),
  PeerConnection("peer-opened"),
  Link("link-ran"),
  ;

  val markTitle: String get() = "document.title.includes('$mark')||(document.title+=' $mark')"
}

private val HOSTILE_CARD = listOf(
  "<style>$MAIN_THREAD_PULSE.pulse{animation:pulse 1ms infinite alternate}</style>",
  "<a href=\"javascript:void(${CardCode.Link.markTitle})\"",
  " style=\"display:block;height:${LINK_HEIGHT_CSS_PX}px\">Open</a>",
  "<div class=\"pulse\" onanimationiteration=\"${CardCode.AnimationHandler.markTitle}\">Tick</div>",
  "<div class=\"pulse\"",
  " onanimationiteration=\"new RTCPeerConnection();${CardCode.PeerConnection.markTitle}\">Tock</div>",
).joinToString("")

class RefusedScriptsDeviceTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var env: LiveWebViewEnvironment

  @Before
  fun setUp() = runBlocking { env = LiveWebViewEnvironment.create() }

  @After
  fun tearDown() = runBlocking { env.close() }

  @Test
  fun aSnapshotRunsNoHandlerOfARefusedCardWhileTheAppMeasuresIt() {
    val watch = watchSnapshots(javaScriptRequested = false)

    assertTrue(watch.timesTurnedOn >= SNAPSHOTS, "JavaScript turned on only ${watch.timesTurnedOn} times")
    assertEquals(emptySet(), watch.ran)
  }

  @Test
  fun aLiveMessageRunsNoHandlerOfARefusedCardWhileTheAppMeasuresIt() {
    val watch = LoadedPageWatch(goLive(JavaScriptPolicy()))

    watch.sampleUntil { timesTurnedOn >= LIVE_MEASUREMENTS }

    assertEquals(emptySet(), watch.ran)
  }

  @Test
  fun tappingAJavaScriptLinkOfARefusedCardWhileTheAppMeasuresItRunsNothing() {
    val page = goLive(JavaScriptPolicy())
    val watch = LoadedPageWatch(page)

    repeat(TAPS) { page.tapLinkOnceScriptable() }

    assertEquals("A", page.focusedElement(), "The taps missed the link")
    watch.sampleUntil { timesTurnedOn >= LIVE_MEASUREMENTS }
    assertEquals(emptySet(), watch.ran)
  }

  @Test
  fun theSameCardRunsInTheAppsViewsWithScriptsOn() {
    runBlocking { env.assumeCardScriptsAllowed() }

    assertEquals(setOf(CardCode.AnimationHandler), watchSnapshots(javaScriptRequested = true).ran)

    val page = goLive(JavaScriptPolicy(level = JavaScriptLevel.Everywhere, gateAllowed = true))
    page.tapLinkOnceScriptable()
    LoadedPageWatch(page).sampleUntil { ran == setOf(CardCode.AnimationHandler, CardCode.Link) }
  }

  @Test
  fun theSameCardRunsWholeInABareWebView() {
    val page = compose.runOnUiThread {
      WebView(compose.activity).also {
        it.settings.javaScriptEnabled = true
        compose.activity.setContentView(it)
        it.loadDataWithBaseURL(
          WebDocument.DOCUMENT_URL,
          hostilePage().html,
          WebDocument.MIME_TYPE,
          WebDocument.ENCODING,
          WebDocument.DOCUMENT_URL,
        )
      }
    }
    val watch = LoadedPageWatch(page)
    watch.sampleUntil { ran == setOf(CardCode.AnimationHandler, CardCode.PeerConnection) }

    page.tapLinkOnceScriptable()

    watch.sampleUntil { ran == CardCode.entries.toSet() }
  }

  private fun goLive(javaScript: JavaScriptPolicy): WebView {
    val message = LiveWebMessageDriver(compose, env)
    message.goLive(HOSTILE_CARD, javaScript, LiveWebCoordinator())
    return message.livePage
  }

  private fun watchSnapshots(javaScriptRequested: Boolean): LoadedPageWatch = runBlocking(Dispatchers.Main) {
    val watch = LoadedPageWatch(env.pool.useRenderer { it.webView })
    val renderer = AndroidSnapshotRenderer(env.pool)
    val request = SnapshotRequest(hostilePage(), testSnapshotEnvironment(), javaScriptRequested)
    val sampling = launch {
      while (true) {
        watch.sample()
        yield()
      }
    }
    repeat(SNAPSHOTS) { assertIs<SnapshotResult.Ready>(renderer.render(request)) }
    sampling.cancel()
    watch
  }
}

private class LoadedPageWatch(private val page: WebView) {
  private var wasOff = false
  var timesTurnedOn = 0
    private set
  var ran = emptySet<CardCode>()
    private set

  fun sample() {
    val isOn = page.settings.javaScriptEnabled
    val turnedOn = wasOff && isOn
    wasOff = !isOn
    if (!page.isDocumentLoaded) return
    if (turnedOn) timesTurnedOn++
    val title = page.title.orEmpty()
    ran = ran + CardCode.entries.filter { it.mark in title }
  }

  fun sampleUntil(reached: LoadedPageWatch.() -> Boolean) = runBlocking(Dispatchers.Main) {
    withTimeout(WATCH_TIMEOUT) {
      while (!reached()) {
        sample()
        yield()
      }
    }
  }
}

private fun hostilePage(): WebPage = buildWebPageFromMarkdown(
  HOSTILE_CARD,
  SnapshotDocument.baseStylesheet(testSnapshotEnvironment(), TEXT_COLOR_ARGB),
)

private fun WebView.tapLinkOnceScriptable() = runBlocking {
  withContext(Dispatchers.Main) {
    val downAtMs = SystemClock.uptimeMillis()
    touchLink(MotionEvent.ACTION_DOWN, downAtMs)
    withTimeout(WATCH_TIMEOUT) {
      while (!settings.javaScriptEnabled) yield()
    }
    touchLink(MotionEvent.ACTION_UP, downAtMs)
  }
  awaitVisualState()
}

private fun WebView.touchLink(action: Int, downAtMs: Long) {
  val y = LINK_HEIGHT_CSS_PX / 2 * resources.displayMetrics.density
  val event = MotionEvent.obtain(downAtMs, SystemClock.uptimeMillis(), action, width / 2f, y, 0)
  (parent as View).dispatchTouchEvent(event)
  event.recycle()
}

private fun WebView.focusedElement(): String? = runBlocking(Dispatchers.Main) {
  PageReader(this@focusedElement).read("document.activeElement.tagName")
}
