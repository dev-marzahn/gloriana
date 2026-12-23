package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.app.recordingCause
import dev.marzahn.gloriana.ui.rendering.web.snapshots.ContentHeight
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotHeightSettler
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotLinkRects
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val INITIAL_LAYOUT_HEIGHT_CSS = 1
private val SNAPSHOT_LOAD_TIMEOUT: Duration = 10.seconds
private val SNAPSHOT_PAINT_TIMEOUT: Duration = 10.seconds

class DesktopSnapshotRenderer(
  private val pool: WebRendererPool<DesktopWebRenderer>,
  private val rendering: CoroutineDispatcher = Dispatchers.IO,
) : SnapshotRenderer {
  override suspend fun render(request: SnapshotRequest): SnapshotResult = withContext(rendering) {
    failingAs(recordingCause(SnapshotResult.Failed::from)) {
      val renderer = pool.acquire()
      try {
        renderOnRenderer(renderer, request)
      } finally {
        failingAs(Unit) { pool.release(renderer) }
      }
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
    if (!loaded) return SnapshotResult.Failed("Timed out waiting for document load")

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

    return captureAndReadLinks(
      contentHeight = contentHeight,
      density = env.density,
      capture = {
        renderer.captureSnapshot(
          logicalWidth = logicalWidth,
          logicalHeight = logicalHeight,
          density = env.density,
          timeout = SNAPSHOT_PAINT_TIMEOUT,
        )
      },
      evaluateString = { expression, timeout ->
        renderer.evaluateIdempotentString(
          expression = expression,
          attemptTimeout = minOf(timeout, DEFAULT_DEVTOOLS_ATTEMPT_TIMEOUT),
        )
      },
    )
  }
}

internal suspend fun captureAndReadLinks(
  contentHeight: ContentHeight,
  density: Float,
  capture: suspend () -> PaintedFrame?,
  evaluateString: suspend (String, Duration) -> String?,
): SnapshotResult {
  val painted = capture() ?: return SnapshotResult.Failed("Snapshot capture returned no frame")
  val rawLinks = evaluateString(
    SnapshotLinkRects.EXTRACT_LINKS_SCRIPT,
    SnapshotLinkRects.LINK_EVAL_TIMEOUT,
  )
  return if (rawLinks == null) {
    SnapshotResult.Failed("Link extraction returned no result")
  } else {
    val targets = SnapshotLinkRects.parseLines(rawLinks, density)
    SnapshotResult.Ready(
      SnapshotBitmap(
        image = painted.bitmap,
        widthPx = painted.widthPx,
        heightPx = painted.heightPx,
        contentHeightPx = maxOf(contentHeight.px, painted.heightPx),
        links = targets.links,
        summaries = targets.summaries,
        probeLimitReached = targets.probeLimitReached,
        heightMeasured = contentHeight.measured,
      ),
    )
  }
}
