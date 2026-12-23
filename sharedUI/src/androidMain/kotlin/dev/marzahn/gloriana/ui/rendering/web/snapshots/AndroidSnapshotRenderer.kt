package dev.marzahn.gloriana.ui.rendering.web.snapshots

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.webkit.WebView
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.live.PageExtent
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TileLayout
import dev.marzahn.gloriana.ui.rendering.web.useRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONTokener
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal sealed interface PageRead {
  data class Value(val text: String?) : PageRead

  data object TimedOut : PageRead
}

internal class PageReader(private val view: WebView) {
  private val enabled = view.settings.javaScriptEnabled
  private var pending = 0

  suspend fun read(
    script: String,
    timeout: Duration = VISUAL_STATE_TIMEOUT,
  ): String? = when (val result = readResult(script, timeout)) {
    is PageRead.Value -> result.text
    PageRead.TimedOut -> null
  }

  @SuppressLint("SetJavaScriptEnabled")
  suspend fun readResult(script: String, timeout: Duration = VISUAL_STATE_TIMEOUT): PageRead {
    if (!enabled && pending == 0) view.settings.javaScriptEnabled = true
    pending++
    return try {
      withTimeoutOrNull(timeout) {
        PageRead.Value(
          decodeJsString(
            suspendCancellableCoroutine<String?> { continuation ->
              view.evaluateJavascript(script) { value ->
                if (continuation.isActive) continuation.resume(value)
              }
            },
          ),
        )
      } ?: PageRead.TimedOut
    } finally {
      pending--
      if (!enabled && pending == 0) view.settings.javaScriptEnabled = false
    }
  }

  private fun decodeJsString(raw: String?): String? = try {
    raw?.let { JSONTokener(it).nextValue() as? String }
  } catch (_: JSONException) {
    null
  }
}

private const val INITIAL_LAYOUT_HEIGHT_PX = 1
private val SNAPSHOT_LOAD_TIMEOUT: Duration = 10.seconds
private val VISUAL_STATE_TIMEOUT: Duration = 2.seconds

internal data class SnapshotTimeouts(
  val load: Duration = SNAPSHOT_LOAD_TIMEOUT,
  val extentRead: Duration = VISUAL_STATE_TIMEOUT,
  val linkEval: Duration = SnapshotLinkRects.LINK_EVAL_TIMEOUT,
)

class AndroidSnapshotRenderer internal constructor(
  private val pool: WebRendererPool<AndroidWebRenderer>,
  private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
  private val timeouts: SnapshotTimeouts,
  private val awaitVisualState: suspend (WebView) -> Boolean = { it.awaitVisualState(VISUAL_STATE_TIMEOUT) },
) : SnapshotRenderer {
  constructor(
    pool: WebRendererPool<AndroidWebRenderer>,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
  ) : this(pool, mainDispatcher, SnapshotTimeouts())

  @Suppress("TooGenericExceptionCaught")
  override suspend fun render(request: SnapshotRequest): SnapshotResult = try {
    pool.useRenderer(dark = request.environment.theme.dark) { renderer ->
      renderOnRenderer(renderer, request)
    }
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (failure: Throwable) {
    SnapshotResult.Failed.from(failure)
  }

  private suspend fun renderOnRenderer(
    renderer: AndroidWebRenderer,
    request: SnapshotRequest,
  ): SnapshotResult = withContext(mainDispatcher) {
    val webView = renderer.webView
    val widthPx = request.environment.widthPx
    prepareWebView(webView, widthPx, INITIAL_LAYOUT_HEIGHT_PX)

    val loaded = renderer.loadAndAwaitFinished(
      page = request.page,
      javaScriptRequested = request.javaScriptRequested,
      timeout = timeouts.load,
    )
    if (!loaded) return@withContext failed("Timed out waiting for document load")

    if (!awaitVisualState(webView)) {
      return@withContext failed("Timed out waiting for initial visual state")
    }
    val contentHeight = measureContentHeight(webView, request.environment)
    val contentHeightPx = contentHeight.px
    if (request.offsetYPx >= contentHeightPx) {
      return@withContext failed("Offset ${request.offsetYPx} past content height $contentHeightPx")
    }
    val remainingHeightPx = contentHeightPx - request.offsetYPx
    val maxForOffsetPx = if (request.offsetYPx == 0) {
      minOf(request.maxHeightPx, TileLayout.slicesFor(contentHeightPx).first().heightPx)
    } else {
      request.maxHeightPx
    }
    val snapshotHeightPx = minOf(maxForOffsetPx, remainingHeightPx)
    layoutWebView(webView, widthPx, snapshotHeightPx)
    if (request.offsetYPx > 0 && !awaitVisualState(webView)) {
      return@withContext failed("Timed out waiting for offset visual state")
    }
    webView.scrollTo(0, request.offsetYPx)
    webView.invalidate()
    if (!awaitVisualState(webView)) {
      return@withContext failed("Timed out waiting for scrolled visual state")
    }

    val bitmap = createBitmap(widthPx, snapshotHeightPx)
    val canvas = Canvas(bitmap)
    canvas.translate(0f, -webView.scrollY.toFloat())
    webView.draw(canvas)
    if (!awaitVisualState(webView)) {
      return@withContext failed("Timed out waiting for drawn visual state")
    }
    val linkRead = PageReader(webView).readResult(SnapshotLinkRects.EXTRACT_LINKS_SCRIPT, timeouts.linkEval)
    if (linkRead !is PageRead.Value) {
      return@withContext failed("Link extraction failed")
    }
    val targets = SnapshotLinkRects.parseLines(linkRead.text, request.environment.density)

    SnapshotResult.Ready(
      SnapshotBitmap(
        image = bitmap.asImageBitmap(),
        widthPx = widthPx,
        heightPx = snapshotHeightPx,
        contentHeightPx = contentHeightPx,
        offsetYPx = request.offsetYPx,
        links = targets.links,
        summaries = targets.summaries,
        probeLimitReached = targets.probeLimitReached,
        heightMeasured = contentHeight.measured,
      ),
    )
  }

  private suspend fun measureContentHeight(webView: WebView, environment: SnapshotEnvironment): ContentHeight {
    val extent = PageReader(webView).read(PageExtent.READ, timeouts.extentRead)
    val extentPx = PageExtent.devicePx(extent, environment.density)
    if (extentPx != null) {
      return ContentHeight(maxOf(extentPx, 1), measured = true)
    }
    val fallbackHeightPx = ceil(environment.fontSizeCssPx * environment.density).toInt()
    return SnapshotHeightSettler.settleContentHeight(
      contentHeightCss = webView::getContentHeight,
      nextFrame = { val _ = awaitVisualState(webView) },
      density = environment.density,
      fallbackHeightPx = fallbackHeightPx,
    )
  }

  private fun prepareWebView(webView: WebView, widthPx: Int, heightPx: Int) {
    webView.setBackgroundColor(Color.TRANSPARENT)
    webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    webView.isVerticalScrollBarEnabled = false
    webView.isHorizontalScrollBarEnabled = false
    layoutWebView(webView, widthPx, heightPx)
  }
}

private val visualStateIds = AtomicLong(1L)

internal fun layoutWebView(webView: WebView, widthPx: Int, heightPx: Int) {
  val widthSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
  val heightSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
  webView.measure(widthSpec, heightSpec)
  webView.layout(0, 0, widthPx, heightPx)
}

internal suspend fun WebView.awaitVisualState(timeout: Duration): Boolean {
  val requestId = visualStateIds.getAndIncrement()
  return withTimeoutOrNull(timeout) {
    suspendCancellableCoroutine { continuation ->
      postVisualStateCallback(
        requestId,
        object : WebView.VisualStateCallback() {
          override fun onComplete(id: Long) {
            if (id == requestId && continuation.isActive) continuation.resume(true)
          }
        },
      )
    }
  } ?: false
}

private fun failed(reason: String): SnapshotResult.Failed = SnapshotResult.Failed(reason)
