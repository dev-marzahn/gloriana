package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotHeightSettler
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotLinkRects
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val INITIAL_LAYOUT_HEIGHT_CSS = 1
private val LINK_EVAL_TIMEOUT: Duration = 10.seconds
private val SNAPSHOT_LOAD_TIMEOUT: Duration = 10.seconds
private val SNAPSHOT_PAINT_TIMEOUT: Duration = 10.seconds

class DesktopSnapshotRenderer(
  private val pool: WebRendererPool<DesktopWebRenderer>,
) : SnapshotRenderer {
  @Suppress("TooGenericExceptionCaught")
  override suspend fun render(request: SnapshotRequest): SnapshotResult = withContext(Dispatchers.IO) {
    try {
      pool.useRenderer { renderer ->
        renderOnRenderer(renderer, request)
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Throwable) {
      SnapshotResult.Failed
    }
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
    val contentHeight = SnapshotHeightSettler.resolveContentHeight(
      contentHeightCss = contentHeightCss,
      density = env.density,
      fallbackHeightPx = fallbackHeightPx,
    )
    val contentHeightPx = contentHeight.px
    val snapshotHeightPx = contentHeightPx.coerceIn(1, request.maxHeightPx)
    val logicalHeight = ceil(snapshotHeightPx / env.density).toInt().coerceAtLeast(1)

    val painted = renderer.captureSnapshot(
      logicalWidth = logicalWidth,
      logicalHeight = logicalHeight,
      density = env.density,
      timeout = SNAPSHOT_PAINT_TIMEOUT,
    )
    return if (painted == null) {
      SnapshotResult.Failed
    } else {
      val rawLinks = renderer.evaluateString(
        expression = SnapshotLinkRects.EXTRACT_LINKS_SCRIPT,
        timeout = LINK_EVAL_TIMEOUT,
      )
      val targets = SnapshotLinkRects.parseLines(rawLinks, env.density)
      val finalContentHeightPx = maxOf(contentHeightPx, painted.heightPx)
      SnapshotResult.Ready(
        SnapshotBitmap(
          image = painted.bitmap,
          widthPx = painted.widthPx,
          heightPx = painted.heightPx,
          contentHeightPx = finalContentHeightPx,
          links = targets.links,
          summaries = targets.summaries,
          probeLimitReached = targets.probeLimitReached,
          heightMeasured = contentHeight.measured,
        ),
      )
    }
  }
}
