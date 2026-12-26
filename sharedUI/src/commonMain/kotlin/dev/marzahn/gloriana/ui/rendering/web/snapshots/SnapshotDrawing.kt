package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TileLayout
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal val VISUAL_STATE_TIMEOUT: Duration = 2.seconds

internal interface DrawablePage {
  fun requestVisualState(onReached: () -> Unit)

  suspend fun readExtentPx(): Int?

  fun contentHeightCss(): Int

  fun layOut(heightPx: Int)

  fun scrollTo(offsetYPx: Int)

  fun draw(heightPx: Int): ImageBitmap

  suspend fun readTargets(): SnapshotTargets?
}

internal class SnapshotDrawing(private val page: DrawablePage, private val request: SnapshotRequest) {
  suspend fun draw(): SnapshotResult = onceReached("initial") {
    val content = measureContentHeight()
    if (request.offsetYPx < content.px) {
      drawPart(content)
    } else {
      SnapshotResult.Failed("Offset ${request.offsetYPx} past content height ${content.px}")
    }
  }

  private suspend fun drawPart(content: ContentHeight): SnapshotResult {
    val heightPx = partHeightPx(content.px)
    page.layOut(heightPx)
    return if (request.offsetYPx > 0) {
      onceReached("offset") { scrollAndDraw(content, heightPx) }
    } else {
      scrollAndDraw(content, heightPx)
    }
  }

  private suspend fun scrollAndDraw(content: ContentHeight, heightPx: Int): SnapshotResult {
    page.scrollTo(request.offsetYPx)
    return onceReached("scrolled") {
      val image = page.draw(heightPx)
      onceReached("drawn") { withTargets(image, content) }
    }
  }

  private suspend fun withTargets(image: ImageBitmap, content: ContentHeight): SnapshotResult =
    page.readTargets()
      ?.let { SnapshotResult.Ready(SnapshotBitmap(image, content, request.offsetYPx, it)) }
      ?: SnapshotResult.Failed("Link extraction failed")

  private fun partHeightPx(contentHeightPx: Int): Int {
    val maxHeightPx = if (request.offsetYPx == 0) {
      minOf(request.maxHeightPx, TileLayout.slicesFor(contentHeightPx).first().heightPx)
    } else {
      request.maxHeightPx
    }
    return minOf(maxHeightPx, contentHeightPx - request.offsetYPx)
  }

  private suspend fun measureContentHeight(): ContentHeight {
    val extentPx = page.readExtentPx()
    if (extentPx != null) return ContentHeight(maxOf(extentPx, 1), measured = true)
    val environment = request.environment
    return SnapshotHeightSettler.settleContentHeight(
      contentHeightCss = page::contentHeightCss,
      nextFrame = { val _ = awaitVisualState() },
      density = environment.density,
      fallbackHeightPx = ceil(environment.fontSizeCssPx * environment.density).toInt(),
    )
  }

  private suspend fun onceReached(visualState: String, next: suspend () -> SnapshotResult): SnapshotResult =
    if (awaitVisualState()) {
      next()
    } else {
      SnapshotResult.Failed("Timed out waiting for $visualState visual state")
    }

  private suspend fun awaitVisualState(): Boolean =
    visualStateReachedWithin(VISUAL_STATE_TIMEOUT, page::requestVisualState)
}

internal suspend fun visualStateReachedWithin(
  timeout: Duration,
  requestVisualState: (onReached: () -> Unit) -> Unit,
): Boolean = withTimeoutOrNull(timeout) {
  suspendCancellableCoroutine { continuation ->
    requestVisualState { if (continuation.isActive) continuation.resume(true) }
  }
} ?: false
