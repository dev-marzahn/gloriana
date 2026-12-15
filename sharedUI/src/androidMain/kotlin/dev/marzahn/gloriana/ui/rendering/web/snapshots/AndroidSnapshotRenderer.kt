package dev.marzahn.gloriana.ui.rendering.web.snapshots

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.webkit.WebView
import androidx.compose.ui.graphics.asImageBitmap
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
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

private const val INITIAL_LAYOUT_HEIGHT_PX = 1
private val SNAPSHOT_LOAD_TIMEOUT: Duration = 10.seconds
private val VISUAL_STATE_TIMEOUT: Duration = 2.seconds

class AndroidSnapshotRenderer(
  private val pool: WebRendererPool<AndroidWebRenderer>,
  private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : SnapshotRenderer {
  private val visualStateIds = AtomicLong(1L)

  @Suppress("TooGenericExceptionCaught")
  override suspend fun render(request: SnapshotRequest): SnapshotResult = try {
    pool.useRenderer(dark = request.environment.theme.dark) { renderer ->
      renderOnRenderer(renderer, request)
    }
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (_: Throwable) {
    SnapshotResult.Failed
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
      timeout = SNAPSHOT_LOAD_TIMEOUT,
    )
    if (!loaded) return@withContext SnapshotResult.Failed

    awaitVisualState(webView)
    val fallbackHeightPx = ceil(request.environment.fontSizeCssPx * request.environment.density).toInt()
    val contentHeightPx = SnapshotHeightSettler.resolveContentHeightPx(
      contentHeightCss = webView.contentHeight,
      density = request.environment.density,
      fallbackHeightPx = fallbackHeightPx,
    )
    if (request.offsetYPx >= contentHeightPx) {
      return@withContext SnapshotResult.Failed
    }
    val remainingHeightPx = contentHeightPx - request.offsetYPx
    val maxForOffsetPx = if (request.offsetYPx == 0) {
      minOf(request.maxHeightPx, TileLayout.slicesFor(contentHeightPx).first().heightPx)
    } else {
      request.maxHeightPx
    }
    val snapshotHeightPx = minOf(maxForOffsetPx, remainingHeightPx)
    layoutWebView(webView, widthPx, snapshotHeightPx)
    webView.scrollTo(0, request.offsetYPx)
    webView.invalidate()
    awaitVisualState(webView)

    val bitmap = Bitmap.createBitmap(widthPx, snapshotHeightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.translate(0f, -webView.scrollY.toFloat())
    webView.draw(canvas)
    val links = collectLinkRects(webView, request.environment.density)

    SnapshotResult.Ready(
      SnapshotBitmap(
        image = bitmap.asImageBitmap(),
        widthPx = widthPx,
        heightPx = snapshotHeightPx,
        contentHeightPx = contentHeightPx,
        offsetYPx = request.offsetYPx,
        links = links,
      ),
    )
  }

  private fun prepareWebView(webView: WebView, widthPx: Int, heightPx: Int) {
    webView.setBackgroundColor(Color.TRANSPARENT)
    webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    webView.isVerticalScrollBarEnabled = false
    webView.isHorizontalScrollBarEnabled = false
    layoutWebView(webView, widthPx, heightPx)
  }

  private fun layoutWebView(webView: WebView, widthPx: Int, heightPx: Int) {
    val widthSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
    val heightSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
    webView.measure(widthSpec, heightSpec)
    webView.layout(0, 0, widthPx, heightPx)
  }

  private suspend fun collectLinkRects(webView: WebView, density: Float): List<SnapshotLinkRect> {
    val raw = evaluateWithTemporaryJs(webView, SnapshotLinkRects.EXTRACT_LINKS_SCRIPT)
    val decoded = decodeAndroidJsString(raw)
    return SnapshotLinkRects.parseLines(decoded, density)
  }

  @SuppressLint("SetJavaScriptEnabled")
  private suspend fun evaluateWithTemporaryJs(webView: WebView, script: String): String? {
    val previousJs = webView.settings.javaScriptEnabled
    return try {
      if (!previousJs) webView.settings.javaScriptEnabled = true
      withTimeoutOrNull(VISUAL_STATE_TIMEOUT) {
        suspendCancellableCoroutine<String?> { continuation ->
          webView.evaluateJavascript(script) { value ->
            if (continuation.isActive) continuation.resume(value)
          }
        }
      }
    } finally {
      if (!previousJs) webView.settings.javaScriptEnabled = false
    }
  }

  private fun decodeAndroidJsString(raw: String?): String? = if (raw.isNullOrBlank() || raw == "null") {
    null
  } else {
    try {
      JSONTokener(raw).nextValue() as? String
    } catch (_: JSONException) {
      null
    }
  }

  private suspend fun awaitVisualState(webView: WebView) {
    val requestId = visualStateIds.getAndIncrement()
    withTimeoutOrNull(VISUAL_STATE_TIMEOUT) {
      suspendCancellableCoroutine { continuation ->
        webView.postVisualStateCallback(
          requestId,
          object : WebView.VisualStateCallback() {
            override fun onComplete(id: Long) {
              if (id == requestId && continuation.isActive) {
                continuation.resume(Unit)
              }
            }
          },
        )
      }
    }
  }
}
