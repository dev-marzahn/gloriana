package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.ui.rendering.web.live.PageExtent
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TileLayout
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal val SNAPSHOT_STEP_TIMEOUT: Duration = 10.seconds

internal sealed interface PageRead {
  data class Value(val text: String?) : PageRead

  data object TimedOut : PageRead
}

internal interface DrawablePage {
  fun requestVisualState(onReached: () -> Unit)

  suspend fun readExtent(): PageRead

  fun layOut(heightPx: Int)

  fun scrollTo(offsetYPx: Int)

  fun draw(heightPx: Int): ImageBitmap

  suspend fun readTargets(): SnapshotTargets?
}

internal class SnapshotDrawing(private val page: DrawablePage, private val request: SnapshotRequest) {
  suspend fun draw(): SnapshotResult = onceReached("initial") {
    when (val extent = page.readExtent()) {
      is PageRead.Value ->
        contentHeight(extent.text)
          ?.let { drawPartOf(it) }
          ?: SnapshotResult.Failed("The page answered without a height")
      PageRead.TimedOut -> SnapshotResult.Failed("Timed out reading the page's height")
    }
  }

  private suspend fun drawPartOf(content: ContentHeight): SnapshotResult {
    if (request.offsetYPx >= content.px) {
      return SnapshotResult.Failed("Offset ${request.offsetYPx} past content height ${content.px}")
    }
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

  private fun contentHeight(extent: String?): ContentHeight? =
    extent?.toFloatOrNull()?.takeIf(Float::isFinite)?.let { extentCssPx ->
      val extentPx = PageExtent.devicePx(extentCssPx, request.environment.density)
      ContentHeight(maxOf(extentPx, 1), measured = true)
    }

  private suspend fun onceReached(visualState: String, next: suspend () -> SnapshotResult): SnapshotResult =
    if (awaitVisualState()) {
      next()
    } else {
      SnapshotResult.Failed("Timed out waiting for $visualState visual state")
    }

  private suspend fun awaitVisualState(): Boolean =
    visualStateReachedWithin(SNAPSHOT_STEP_TIMEOUT, page::requestVisualState)
}

internal suspend fun visualStateReachedWithin(
  timeout: Duration,
  requestVisualState: (onReached: () -> Unit) -> Unit,
): Boolean = withTimeoutOrNull(timeout) {
  suspendCancellableCoroutine { continuation ->
    requestVisualState { if (continuation.isActive) continuation.resume(true) }
  }
} ?: false
