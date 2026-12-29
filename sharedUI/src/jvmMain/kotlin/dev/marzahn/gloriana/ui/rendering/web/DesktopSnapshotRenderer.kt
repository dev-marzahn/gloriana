package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.geometry.Rect
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.app.recordingCause
import dev.marzahn.gloriana.ui.rendering.web.snapshots.ContentHeight
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotHeightSettler
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotLinkRects
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotTargets
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TileLayout
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val INITIAL_LAYOUT_HEIGHT_CSS = 1
private val SNAPSHOT_LOAD_TIMEOUT: Duration = 10.seconds
private val SNAPSHOT_PAINT_TIMEOUT: Duration = 10.seconds

private fun scrollScript(topCssPx: Double): String = "window.scrollTo({top:$topCssPx,behavior:'instant'});"

private fun scrollHoldingElementsWherePicturedScript(topCssPx: Double): String = """
  const topOnPage = (element) => element.getBoundingClientRect().top + window.scrollY;
  const fixedElements = [];
  for (const element of document.querySelectorAll('*')) {
    const position = getComputedStyle(element).position;
    if (position === 'fixed') {
      fixedElements.push({ element, picturedTop: topOnPage(element) });
    } else if (position === 'sticky') {
      const pictured = { left: element.offsetLeft, top: element.offsetTop };
      element.style.setProperty('position', 'relative', 'important');
      element.style.setProperty('inset', 'auto', 'important');
      const left = pictured.left - element.offsetLeft, top = pictured.top - element.offsetTop;
      element.style.setProperty('left', left + 'px', 'important');
      element.style.setProperty('top', top + 'px', 'important');
    }
  }
  ${scrollScript(topCssPx)}
  for (const { element, picturedTop } of fixedElements) {
    element.style.setProperty('transition', 'none', 'important');
    const down = picturedTop - topOnPage(element);
    const { marginTop, marginBottom } = getComputedStyle(element);
    element.style.setProperty('margin-top', parseFloat(marginTop) + down + 'px', 'important');
    element.style.setProperty('margin-bottom', parseFloat(marginBottom) - down + 'px', 'important');
  }
"""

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
    val logicalWidth = cssPxCovering(env.widthPx, env.density)
    renderer.configureViewport(DesktopViewport(logicalWidth, INITIAL_LAYOUT_HEIGHT_CSS, env.density))

    val loaded = renderer.loader.loadAndAwaitFinished(
      page = request.page,
      javaScriptRequested = request.javaScriptRequested,
      timeout = SNAPSHOT_LOAD_TIMEOUT,
      onLinkTap = null,
    )
    return if (loaded) {
      renderer.drawLoadedPage(request, logicalWidth)
    } else {
      SnapshotResult.Failed("Timed out waiting for document load")
    }
  }
}

private suspend fun DesktopWebRenderer.drawLoadedPage(request: SnapshotRequest, logicalWidth: Int): SnapshotResult {
  val env = request.environment
  val contentHeight = SnapshotHeightSettler.resolveContentHeight(
    contentHeightCss = devTools.contentHeightCss(),
    density = env.density,
    fallbackHeightPx = ceil(env.fontSizeCssPx * env.density).toInt(),
  )
  val slices = TileLayout.slicesFor(contentHeight.px)
  val slice = slices.firstOrNull { request.offsetYPx < it.bottomPx }
    ?: return SnapshotResult.Failed("Offset ${request.offsetYPx} past content height ${contentHeight.px}")
  val part = SnapshotPart(
    offsetYPx = request.offsetYPx,
    heightPx = minOf(request.maxHeightPx, slice.bottomPx - request.offsetYPx),
  )
  val sameViewportForEveryPart =
    DesktopViewport(logicalWidth, cssPxCovering(slices.first().heightPx, env.density), env.density)
  return drawPart(part, sameViewportForEveryPart, contentHeight)
}

private suspend fun DesktopWebRenderer.drawPart(
  part: SnapshotPart,
  viewport: DesktopViewport,
  contentHeight: ContentHeight,
): SnapshotResult {
  val image = captureSnapshot(viewport, part, SNAPSHOT_PAINT_TIMEOUT)
    ?: return SnapshotResult.Failed("Snapshot capture returned no frame")
  return when (val targets = readTargets(part, viewport.density)) {
    null -> SnapshotResult.Failed("Link extraction returned no result")
    else -> SnapshotResult.Ready(SnapshotBitmap(image, contentHeight, part.offsetYPx, targets))
  }
}

private suspend fun DesktopWebRenderer.readTargets(part: SnapshotPart, density: Float): SnapshotTargets? {
  val topCssPx = part.topCssPx(density)
  val scrollToPart =
    if (part.offsetYPx > 0) scrollHoldingElementsWherePicturedScript(topCssPx) else scrollScript(topCssPx)
  val answer = devTools.evaluateIdempotentString(
    expression = """
      (() => {
        $scrollToPart
        return window.scrollY + '\n' + ${SnapshotLinkRects.EXTRACT_LINKS_SCRIPT};
      })()
    """.trimIndent(),
    limit = SNAPSHOT_PAINT_TIMEOUT,
    askAgainAfter = ASK_SLOW_WORK_AGAIN_AFTER,
  )
  val windowTopCssPx = answer?.substringBefore('\n')?.toFloatOrNull() ?: return null
  return SnapshotLinkRects.parseLines(answer.substringAfter('\n'), density)
    .movedInto(part, windowTopPx = windowTopCssPx * density)
}

private fun SnapshotTargets.movedInto(part: SnapshotPart, windowTopPx: Float): SnapshotTargets {
  fun Rect.inPart(): Rect? = translate(0f, windowTopPx - part.offsetYPx)
    .let { it.copy(top = it.top.coerceAtLeast(0f), bottom = it.bottom.coerceAtMost(part.heightPx.toFloat())) }
    .takeUnless { it.isEmpty }
  return SnapshotTargets(
    links = links.mapNotNull { link ->
      Rect(link.leftPx, link.topPx, link.rightPx, link.bottomPx).inPart()
        ?.let { link.copy(topPx = it.top, bottomPx = it.bottom) }
    },
    summaries = summaries.mapNotNull { row -> row.bounds.inPart()?.let { row.copy(bounds = it) } },
    probeLimitReached = probeLimitReached,
  )
}
