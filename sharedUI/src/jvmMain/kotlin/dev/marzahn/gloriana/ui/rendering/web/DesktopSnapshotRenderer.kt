package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotHeightSettler
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotLinkRect
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotLinkRects
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.cef.browser.CefDevToolsClient
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val INITIAL_LAYOUT_HEIGHT_CSS = 1
private const val LINK_EVAL_TIMEOUT_MS: Long = 5_000L
private val SNAPSHOT_LOAD_TIMEOUT: Duration = 10.seconds
private val SNAPSHOT_PAINT_TIMEOUT: Duration = 10.seconds

class DesktopSnapshotRenderer(
  private val pool: WebRendererPool<DesktopWebRenderer>,
) : SnapshotRenderer {
  @Suppress("TooGenericExceptionCaught")
  override suspend fun render(request: SnapshotRequest): SnapshotResult = try {
    pool.useRenderer { renderer ->
      renderOnRenderer(renderer, request)
    }
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (_: Throwable) {
    SnapshotResult.Failed
  }

  private suspend fun renderOnRenderer(
    renderer: DesktopWebRenderer,
    request: SnapshotRequest,
  ): SnapshotResult {
    val env = request.environment
    val logicalWidth = ceil(env.widthPx / env.density).toInt().coerceAtLeast(1)
    renderer.configureViewport(logicalWidth, INITIAL_LAYOUT_HEIGHT_CSS, env.density)

    val loaded = renderer.loadAndAwaitFinished(
      page = request.page,
      javaScriptRequested = request.javaScriptRequested,
      timeout = SNAPSHOT_LOAD_TIMEOUT,
      onLinkTap = null,
    )
    if (!loaded) return SnapshotResult.Failed

    val contentHeightCss = renderer.measureContentHeightCss()
    val fallbackHeightPx = ceil(env.fontSizeCssPx * env.density).toInt()
    val contentHeightPx = SnapshotHeightSettler.resolveContentHeightPx(
      contentHeightCss = contentHeightCss,
      density = env.density,
      fallbackHeightPx = fallbackHeightPx,
    )
    val snapshotHeightPx = contentHeightPx.coerceIn(1, request.maxHeightPx)
    val logicalHeight = ceil(snapshotHeightPx / env.density).toInt().coerceAtLeast(1)

    val painted = renderer.capturePaint(
      logicalWidth = logicalWidth,
      logicalHeight = logicalHeight,
      density = env.density,
      expectedWidthPx = env.widthPx,
      expectedHeightPx = snapshotHeightPx,
      timeout = SNAPSHOT_PAINT_TIMEOUT,
    )
    return if (painted == null) {
      SnapshotResult.Failed
    } else {
      val links = collectDesktopLinkRects(renderer, env.density)
      val finalContentHeightPx = maxOf(contentHeightPx, painted.heightPx)
      SnapshotResult.Ready(
        SnapshotBitmap(
          image = painted.bitmap,
          widthPx = painted.widthPx,
          heightPx = painted.heightPx,
          contentHeightPx = finalContentHeightPx,
          links = links,
        ),
      )
    }
  }
}

private suspend fun collectDesktopLinkRects(
  renderer: DesktopWebRenderer,
  density: Float,
): List<SnapshotLinkRect> = withContext(Dispatchers.IO) {
  val raw = try {
    val params = buildJsonObject {
      put("expression", SnapshotLinkRects.EXTRACT_LINKS_SCRIPT)
      put("returnByValue", true)
    }.toString()
    val result = CefDevToolsClient(renderer.browser).use { devTools ->
      devTools.executeDevToolsMethod("Runtime.evaluate", params).get(LINK_EVAL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    }
    result?.let { Json.parseToJsonElement(it).jsonObject["result"]?.jsonObject?.get("value")?.jsonPrimitive?.content }
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (_: ExecutionException) {
    null
  } catch (_: TimeoutException) {
    null
  } catch (_: InterruptedException) {
    Thread.currentThread().interrupt()
    null
  } catch (_: IllegalArgumentException) {
    null
  }
  SnapshotLinkRects.parseLines(raw, density)
}
