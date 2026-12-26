package dev.marzahn.gloriana.ui.rendering.web.snapshots

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.webkit.WebView
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import dev.marzahn.gloriana.ui.rendering.web.AndroidWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.live.PageExtent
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

class AndroidSnapshotRenderer internal constructor(
  private val pool: WebRendererPool<AndroidWebRenderer>,
  private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
  private val linkEvalTimeout: Duration = SnapshotLinkRects.LINK_EVAL_TIMEOUT,
  private val requestVisualStateOf: (WebView, onReached: () -> Unit) -> Unit,
) : SnapshotRenderer {
  constructor(
    pool: WebRendererPool<AndroidWebRenderer>,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
  ) : this(pool, mainDispatcher, requestVisualStateOf = WebView::requestVisualState)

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
      timeout = SNAPSHOT_LOAD_TIMEOUT,
    )
    if (!loaded) return@withContext SnapshotResult.Failed("Timed out waiting for document load")

    SnapshotDrawing(drawablePage(webView, request.environment), request).draw()
  }

  private fun drawablePage(webView: WebView, environment: SnapshotEnvironment) = object : DrawablePage {
    private val reader = PageReader(webView)

    override fun requestVisualState(onReached: () -> Unit) = requestVisualStateOf(webView, onReached)

    override suspend fun readExtentPx(): Int? =
      PageExtent.devicePx(reader.read(PageExtent.READ), environment.density)

    override fun contentHeightCss(): Int = webView.contentHeight

    override fun layOut(heightPx: Int) = layoutWebView(webView, environment.widthPx, heightPx)

    override fun scrollTo(offsetYPx: Int) {
      webView.scrollTo(0, offsetYPx)
      webView.invalidate()
    }

    override fun draw(heightPx: Int): ImageBitmap {
      val bitmap = createBitmap(environment.widthPx, heightPx)
      val canvas = Canvas(bitmap)
      canvas.translate(0f, -webView.scrollY.toFloat())
      webView.draw(canvas)
      return bitmap.asImageBitmap()
    }

    override suspend fun readTargets(): SnapshotTargets? =
      when (val read = reader.readResult(SnapshotLinkRects.EXTRACT_LINKS_SCRIPT, linkEvalTimeout)) {
        is PageRead.Value -> SnapshotLinkRects.parseLines(read.text, environment.density)
        PageRead.TimedOut -> null
      }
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

internal suspend fun WebView.awaitVisualState(timeout: Duration): Boolean =
  visualStateReachedWithin(timeout, ::requestVisualState)

private fun WebView.requestVisualState(onReached: () -> Unit) {
  val requestId = visualStateIds.getAndIncrement()
  postVisualStateCallback(
    requestId,
    object : WebView.VisualStateCallback() {
      override fun onComplete(id: Long) {
        if (id == requestId) onReached()
      }
    },
  )
}
